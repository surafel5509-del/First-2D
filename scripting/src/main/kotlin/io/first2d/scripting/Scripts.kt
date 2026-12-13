package io.first2d.scripting

import io.first2d.engine.Entity
import org.luaj.vm2.*
import org.luaj.vm2.compiler.LuaC
import org.luaj.vm2.lib.*
import org.luaj.vm2.lib.MathLib

/**
 * Sandboxed Lua behaviours. Every entity instance gets private globals, so script locals are
 * per object. Scripts see only [ScriptApi] calls: no Java bridge, no file, OS or package
 * access, and an instruction budget per entry point. A failure disables that instance.
 */
class Scripts(private val host: ScriptHost) {
    private class Timer(val id: Int, var remaining: Float, val fn: LuaValue, val repeat: Float = 0f) {
        var cancelled = false
    }

    private inner class Instance(val entity: Int, val path: String, val api: ScriptApi) {
        // install() needs the instance (timer handles), the instance needs its globals: bind them
        // after construction rather than during field initialisation.
        val globals: Globals = Globals().also { install(it, api, this) }
        val timers = ArrayList<Timer>()
        /** Handles cancelled from inside their own callback, checked when a repeat re-arms. */
        val cancelled = HashSet<Int>()
        var body: LuaValue = LuaValue.NIL
        var thread: LuaThread? = null
        var sethook: LuaValue = LuaValue.NIL
        var dead = false
        /** Globals of the running thread: the budget hook aborts the resume, never the chunk. */
        var root: Globals = globals
    }

    private val instances = HashMap<Int, Instance>()
    val errors get() = instances.values.count { it.dead }

    fun attach(entity: Entity, path: String, source: String) {
        detach(entity.id)
        if (path.isEmpty()) return
        val instance = Instance(entity.id, path, host.api(entity))
        instances[entity.id] = instance
        try {
            instance.globals.load(DebugLib())
            instance.sethook = instance.globals.get("debug").get("sethook")
            instance.globals.set("debug", LuaValue.NIL)
            instance.body = instance.globals.load(source, path, instance.globals)
            if (!instance.body.isfunction()) host.report("Script $path did not compile")
            instance.thread = LuaThread(instance.globals, instance.body)
            instance.globals.running = instance.thread
            try { instance.thread!!.resume(LuaValue.NIL) } catch (ex: Throwable) { fail(instance, ex) }
            if (!instance.globals.get("update").isfunction()) host.report("Script $path has no update(dt)")
            invoke(instance, "start", arrayOf())
            if (!instance.globals.get("update").isfunction()) host.report("Script $path has no update(dt)")
        } catch (ex: Throwable) {
            instance.dead = true
            host.report("Script $path: ${reason(ex)}")
        }
    }

    fun detach(id: Int) { instances[id]?.dead = true; instances.remove(id) }
    fun clear() { instances.clear() }

    fun update(id: Int, dt: Float) {
        val instance = instances[id] ?: return
        if (instance.dead) return
        // The budget hook belongs to the thread; entering a new call after it fired loses it.
        instance.sethook.invoke(LuaValue.varargsOf(arrayOf(instance.thread!!, LuaValue.NIL,
            LuaValue.EMPTYSTRING, LuaValue.valueOf(0))))
        try { invoke(instance, "update", arrayOf(LuaValue.valueOf(dt.toDouble()))) } finally {
            // The shared hook has no owner, so a script that died in this call would otherwise be
            // aborted a moment later; clearing it here keeps the next script's first call clean.
            instance.sethook.invoke(LuaValue.varargsOf(arrayOf(instance.thread!!, LuaValue.NIL,
                LuaValue.EMPTYSTRING, LuaValue.valueOf(0))))
        }
        if (instance.timers.isEmpty()) return
        val due = ArrayList<Timer>(2)
        // One pass: cancelled timers are dropped, due ones are collected and removed, and the
        // rest keep counting down. Advancing the index on every branch is what keeps this linear.
        var i = 0
        while (i < instance.timers.size) {
            val timer = instance.timers[i]
            if (timer.cancelled) { instance.timers.removeAt(i); continue }
            timer.remaining -= dt
            if (timer.remaining <= 0f) { due.add(timer); instance.timers.removeAt(i) } else i++
        }
        for (timer in due) {
            try { guard(instance); timer.fn.call() } catch (ex: Throwable) { fail(instance, ex) }
            // A repeating timer re-arms itself after the call, keeping its cancellation handle so a
            // script can cancel it from inside its own callback. A dead script stops it for good.
            if (timer.repeat > 0f && !instance.dead && !timer.cancelled) {
                timer.remaining = timer.repeat
                instance.timers.add(timer)
            }
        }
    }

    /** Script signature: collision(otherId, began). Dropping `began` made every hit look like an exit. */
    fun collision(id: Int, other: Int, began: Boolean) =
        invoke(instances[id], "collision", arrayOf(LuaValue.valueOf(other), LuaValue.valueOf(began)))

    fun event(id: Int, message: String) =
        invoke(instances[id], "event", arrayOf(LuaValue.valueOf(message)))

    private fun invoke(instance: Instance?, function: String, args: Array<LuaValue>) {
        if (instance == null || instance.dead) return
        val fn = instance.globals.get(function)
        if (!fn.isfunction()) return
        try {
            guard(instance)
            fn.invoke(LuaValue.varargsOf(args))
        } catch (ex: Throwable) { fail(instance, ex) }
    }

    private val hook = object : ZeroArgFunction() {
        override fun call(): LuaValue = throw Limit()
    }

    private var nextTimer = 1

    /**
     * Timer scheduling shared by after()/every(). Timers live with their script instance, so they
     * die when it does; the maximum count keeps a looping script from growing the list forever.
     */
    private fun schedule(instance: Instance, delay: Float, fn: LuaValue, repeat: Float): Int {
        if (!fn.isfunction()) { host.report("timer needs a function"); return 0 }
        if (instance.timers.size >= MAX_TIMERS) { host.report("timer limit reached"); return 0 }
        val wait = delay.coerceIn(0f, 3600f)
        val timer = Timer(nextTimer++, wait, fn, repeat)
        instance.timers.add(timer)
        return timer.id
    }

    private fun guard(instance: Instance) {
        instance.sethook.invoke(LuaValue.varargsOf(arrayOf(instance.thread!!, hook,
            LuaValue.EMPTYSTRING, LuaValue.valueOf(BUDGET))))
    }

    private class Limit : Error("Script exceeded $BUDGET instructions in one call")

    private fun fail(instance: Instance, ex: Throwable) {
        if (instance.dead) return
        instance.dead = true
        instance.timers.clear()
        host.report("Script ${instance.path} on entity ${instance.entity} stopped: ${reason(ex)}")
    }

    private fun reason(ex: Throwable): String {
        var cause: Throwable = ex
        while (cause.cause != null && cause.cause !== cause) cause = cause.cause!!
        return (cause.message ?: cause.javaClass.simpleName).take(300)
    }

    private fun install(g: Globals, api: ScriptApi, instance: Instance) {
        g.load(BaseLib())
        g.load(PackageLib())
        g.load(StringLib())
        g.load(MathLib())
        LuaC.install(g)
        g.set("log", one { api.log(it.tojstring()); Unit })
        // Progress persistence, one key at a time: scripts never choose files or formats and
        // cannot reach the project document or another entity's data.
        g.set("save", two { key, value ->
            val name = key.checkjstring()
            when {
                value.isboolean() -> api.save(name, value.toboolean())
                value.isnumber() -> if (value.todouble() % 1.0 == 0.0) api.save(name, value.toint())
                    else api.save(name, value.tofloat())
                else -> api.save(name, value.tojstring())
            }
            Unit
        })
        g.set("load", one { key -> api.load(key.checkjstring()) ?: Unit })
        g.set("erase", one { key -> api.erase(key.checkjstring()); Unit })
        g.set("held", one { api.held(it.checkjstring()) })
        g.set("pressed", one { api.pressed(it.checkjstring()) })
        g.set("face", one { api.face(it.toint()); Unit })
        g.set("x", none { api.x() })
        g.set("y", none { api.y() })
        g.set("move", two { a, b -> api.setPosition(a.tofloat(), b.tofloat()); Unit })
        g.set("velocity", two { a, b -> api.velocity(a.tofloat(), b.tofloat()); Unit })
        g.set("velocityX", none { api.velocityX() })
        g.set("velocityY", none { api.velocityY() })
        g.set("ray", two { a, b -> api.ray(a.tofloat(), b.tofloat()) })
        // Movement queries were implemented in the API but never bound; a doc example caught it.
        g.set("grounded", none { api.grounded() })
        g.set("play", one { api.play(it.checkjstring()) })
        g.set("name", one { api.name(it.toint()) })
        g.set("destroy", one { api.destroy(it.toint()); Unit })
        g.set("scene", one { api.scene(it.checkjstring()); Unit })
        g.set("text", two { a, b -> api.text(a.toint(), b.tojstring()); Unit })
        g.set("score", two { a, b -> api.score(a.toint(), b.tofloat()); Unit })
        // spawn(prefabName, x, y) returns the new entity id, or zero when it does not exist.
        g.set("spawn", varargs { args ->
            if (args.narg() < 3) LuaValue.valueOf(0)
            else LuaValue.valueOf(api.spawn(args.arg(1).checkjstring(), args.arg(2).tofloat(), args.arg(3).tofloat()))
        })
        // emit(name[, value]); the value was previously discarded, so listeners lost their payload.
        g.set("emit", varargs { args ->
            api.event(args.arg(1).checkjstring(), if (args.narg() >= 2) args.arg(2).tojstring() else "")
            Unit
        })
        // after(delay, fn) runs fn once; every(interval, fn) repeats. Both return a handle usable
        // with cancel(handle). Delays are clamped so a script cannot stall the scheduler.
        g.set("after", two { delay, fn ->
            LuaValue.valueOf(schedule(instance, delay.tofloat(), fn, 0f))
        })
        g.set("every", two { interval, fn ->
            val period = interval.tofloat().coerceIn(.01f, 3600f)
            LuaValue.valueOf(schedule(instance, period, fn, period))
        })
        g.set("cancel", one { handle ->
            val id = handle.optint(0)
            instance.timers.firstOrNull { it.id == id }?.let { it.cancelled = true }
            instance.cancelled.add(id)
            Unit
        })
        // --- Professional additions ---
        g.set("rotation", none { api.rotation() })
        g.set("rotate", one { api.setRotation(it.tofloat()); Unit })
        g.set("scale", none { api.scale() })
        g.set("setScale", one { api.setScale(it.tofloat()); Unit })
        g.set("time", none { api.time() })
        g.set("distance", one { api.distanceTo(it.toint()) })
        g.set("setEnabled", two { id, on -> api.setEnabled(id.toint(), on.toboolean()); Unit })
        g.set("isEnabled", one { api.enabled(it.toint()) })
        g.set("value", one { api.value(it.toint()) })
        g.set("burst", varargs { args ->
            val id = args.arg(1).toint()
            api.burst(id, if (args.narg() >= 2) args.arg(2).toint() else -1)
        })
        g.set("setPlaying", two { id, on -> api.setPlaying(id.toint(), on.toboolean()) })
        g.set("follow", one { api.follow(it.toint()); Unit })
        g.set("shake", two { a, d -> api.shake(a.tofloat(), d.tofloat()); Unit })
        g.set("setTimeScale", one { api.setTimeScale(it.tofloat()); Unit })
        g.set("random", two { a, b ->
            val low = a.tofloat()
            low + (b.tofloat() - low) * java.util.concurrent.ThreadLocalRandom.current().nextFloat()
        })
    }

    private fun none(body: () -> Any) = object : ZeroArgFunction() {
        override fun call(): LuaValue = conv(body())
    }
    private fun one(body: (LuaValue) -> Any) = object : OneArgFunction() {
        override fun call(a: LuaValue): LuaValue = conv(body(a))
    }
    private fun varargs(body: (Varargs) -> Any) = object : VarArgFunction() {
        override fun invoke(args: Varargs): LuaValue = conv(body(args))
    }

    private fun two(body: (LuaValue, LuaValue) -> Any) = object : TwoArgFunction() {
        override fun call(a: LuaValue, b: LuaValue): LuaValue = conv(body(a, b))
    }
    private fun conv(value: Any): LuaValue = when (value) {
        is LuaValue -> value
        is Boolean -> LuaValue.valueOf(value)
        is Int -> LuaValue.valueOf(value)
        is Float -> LuaValue.valueOf(value.toDouble())
        is Double -> LuaValue.valueOf(value)
        is String -> LuaValue.valueOf(value)
        else -> LuaValue.NIL
    }

    companion object {
        const val BUDGET = 200_000
        const val MAX_TIMERS = 64
    }
}

interface ScriptHost {
    fun api(entity: Entity): ScriptApi
    fun report(message: String)
}
