package dev.first2d.engine.script

import dev.first2d.engine.animation.Ease
import dev.first2d.engine.animation.Tweens
import dev.first2d.engine.core.Point
import org.luaj.vm2.*
import org.luaj.vm2.compiler.LuaC
import org.luaj.vm2.lib.*

/** Hit reported by [LuaGameApi.ray]. */
data class RayReport(val id: String, val point: Point, val normal: Point, val fraction: Float)

/**
 * Narrow, deterministic bridge from an untrusted Lua chunk to game-owned runtime state. The first
 * five members are the original 0.2 contract; everything below is optional and defaults to
 * "unsupported" so older hosts and the validator keep working unchanged.
 */
interface LuaGameApi {
    fun position(id: String): Point?
    fun setPosition(id: String, x: Float, y: Float): Boolean
    fun setVisible(id: String, visible: Boolean): Boolean
    fun message(text: String)
    fun log(text: String)

    /** Ids of the scene objects called [name], in hierarchy order. The runtime refuses an ambiguous name. */
    fun ids(name: String): List<String> = emptyList()
    fun rotation(id: String): Float? = null
    fun setRotation(id: String, degrees: Float): Boolean = false
    fun velocity(id: String): Point? = null
    fun setVelocity(id: String, x: Float, y: Float): Boolean = false
    fun applyForce(id: String, x: Float, y: Float): Boolean = false
    fun applyImpulse(id: String, x: Float, y: Float, atX: Float, atY: Float): Boolean = false
    fun shakeCamera(strength: Float, seconds: Float) = Unit
    fun zoomCamera(target: Float, seconds: Float) = Unit
    fun path(from: Point, to: Point): List<Point> = emptyList()
    fun ray(from: Point, to: Point): RayReport? = null
    fun burst(kind: String, at: Point, amount: Int): Boolean = false
    fun instantiate(sourceId: String, x: Float, y: Float): String? = null
    fun destroy(id: String): Boolean = false
    fun tween(target: String, property: Tweens.Property, from: Float, to: Float, duration: Float,
              ease: Ease, loops: Int, yoyo: Boolean, delay: Float): Int? = null
    fun cancelTween(handle: Int): Boolean = false
    fun cancelTweens(target: String): List<Int> = emptyList()
    fun tweenValue(target: String, property: Tweens.Property): Float? = null
    fun time(): Double = 0.0
    fun score(): Int = 0
    fun playerPosition(): Point? = null
    fun sound(path: String, volume: Float): Boolean = false
    fun saveNumber(key: String): Float? = null
    fun saveFlag(key: String): Boolean? = null
    fun saveText(key: String): String? = null
    fun saveHas(key: String): Boolean = false
    fun saveNumber(key: String, value: Float): Boolean = false
    fun saveFlag(key: String, value: Boolean): Boolean = false
    fun saveText(key: String, value: String): Boolean = false
    fun saveErase(key: String): Boolean = false
}

data class LuaResult(val success: Boolean, val error: String? = null, val instructions: Int = 0)

/**
 * Lua 5.2-compatible sandbox backed by LuaJ's portable core interpreter. No Java bridge, package
 * loader, filesystem, OS, debug, coroutine, or dynamic code loaders are exposed. Every callback is
 * instruction-budgeted; API access is explicit, ID-based, validated and owned by the host.
 *
 * Timers (`game.after` / `game.every`), tween completions and touch events (`game.on_enter` /
 * `game.on_leave`) keep their Lua closures here and run inside the same per-tick budget.
 */
class LuaScriptRuntime(
    source: String,
    private val api: LuaGameApi,
    private val instructionBudget: Int = 50_000,
) {
    companion object {
        const val MAX_SOURCE_CHARS = 65_536
        const val MAX_TIMERS = 64
        const val MAX_HANDLERS = 128
        private const val HOOK_INTERVAL = 100
        fun validate(source: String) {
            require(source.length <= MAX_SOURCE_CHARS) { "Lua script exceeds 64 KiB." }
            runtime(source, NoopApi, 10_000)
        }
        private fun runtime(source: String, api: LuaGameApi, budget: Int) = LuaScriptRuntime(source, api, budget)
    }

    private class Timer(val id: Int, val interval: Float, val callback: LuaValue) {
        var due = 0f
    }

    private val globals: Globals
    private val program: LuaValue
    private var used = 0
    private var started = false
    private var clock = 0.0
    private val timers = ArrayList<Timer>(8)
    private val completions = HashMap<Int, LuaValue>()
    private val onEnter = HashMap<String, MutableList<LuaValue>>()
    private val onLeave = HashMap<String, MutableList<LuaValue>>()
    private var serial = 0

    /** Simulation seconds since on_start. */
    val time get() = clock
    val timerCount get() = timers.size
    val handlerCount get() = onEnter.values.sumOf { it.size } + onLeave.values.sumOf { it.size }

    init {
        require(source.length <= MAX_SOURCE_CHARS) { "Lua script exceeds 64 KiB." }
        require(instructionBudget in 1_000..1_000_000 && instructionBudget % HOOK_INTERVAL == 0) {
            "Instruction budget must be 1,000–1,000,000 in steps of 100."
        }
        globals = Globals().apply {
            load(BaseLib())
            load(PackageLib()) // Bootstrap library registry, removed before script execution.
            load(TableLib())
            load(StringLib())
            load(MathLib())
            LoadState.install(this)
            LuaC.install(this)
        }
        val debug = DebugLib()
        globals.load(debug)
        listOf("io", "os", "package", "require", "dofile", "loadfile", "load", "collectgarbage",
            "pcall", "xpcall", "coroutine", "luajava").forEach { globals.set(it, LuaValue.NIL) }
        installApi()
        val hook = object : ZeroArgFunction() {
            override fun call(): LuaValue {
                used += HOOK_INTERVAL
                if (used > instructionBudget) throw LuaError("script exceeded its $instructionBudget instruction budget")
                return LuaValue.NIL
            }
        }
        globals.get("debug").get("sethook").invoke(LuaValue.varargsOf(
            arrayOf(hook, LuaValue.valueOf(""), LuaValue.valueOf(HOOK_INTERVAL))))
        globals.set("debug", LuaValue.NIL)
        program = globals.load(source, "scene.lua")
    }

    /** Execute top-level declarations and on_start once. Call again only when restarting the scene. */
    fun start(): LuaResult {
        if (started) return LuaResult(true)
        started = true
        return execute {
            program.call()
            callback("on_start")
        }
    }

    /** `on_update(dt)` is optional and runs synchronously inside the engine fixed step, then due timers fire. */
    fun update(dt: Float): LuaResult {
        if (!started) return LuaResult(false, "Call start before update.")
        require(dt > 0f && dt.isFinite())
        return execute {
            clock += dt
            callback("on_update", LuaValue.valueOf(dt.toDouble()))
            fireTimers()
        }
    }

    /** Tween completions observed by the host since the last call. Each callback runs once, budgeted. */
    fun completed(handles: List<Int>): LuaResult {
        if (!started || handles.isEmpty()) return LuaResult(true)
        val ready = handles.mapNotNull { completions.remove(it) }
        if (ready.isEmpty()) return LuaResult(true)
        return execute { for (callback in ready) callback.call() }
    }

    /** The player started or stopped touching [id]; registered handlers run once per edge. */
    fun contact(id: String, entered: Boolean): LuaResult {
        if (!started) return LuaResult(true)
        val handlers = (if (entered) onEnter else onLeave)[id] ?: return LuaResult(true)
        return execute { for (handler in handlers) handler.call() }
    }

    fun cancelTimer(id: Int): Boolean = timers.removeAll { it.id == id }
    fun clearTimers() { timers.clear() }

    private fun fireTimers() {
        if (timers.isEmpty()) return
        var guard = 0
        while (guard++ < MAX_TIMERS * 2) {
            val due = timers.filter { it.due <= clock }.minByOrNull { it.due }?.id ?: return
            val timer = timers.first { it.id == due }
            if (timer.interval <= 0f) timers.remove(timer) else timer.due += timer.interval
            timer.callback.call()
        }
    }

    private inline fun execute(block: () -> Unit): LuaResult {
        used = 0
        return try {
            block()
            LuaResult(true, instructions = used)
        } catch (error: Throwable) {
            val message = error.message?.lineSequence()?.firstOrNull()?.take(240) ?: error.javaClass.simpleName
            LuaResult(false, message, used)
        }
    }
    private fun callback(name: String, vararg args: LuaValue) {
        val function = globals.get(name)
        if (function.isfunction()) function.invoke(LuaValue.varargsOf(args))
    }

    private fun point(value: Point?): LuaValue = if (value == null) LuaValue.NIL else
        LuaTable().apply { set("x", value.x.toDouble()); set("y", value.y.toDouble()) }

    private fun table(vararg pairs: Any): LuaTable {
        val table = LuaTable()
        var i = 0
        while (i < pairs.size) { table.set(pairs[i] as String, toLua(pairs[i + 1])); i += 2 }
        return table
    }
    private fun toLua(value: Any): LuaValue = when (value) {
        is Int -> LuaValue.valueOf(value)
        is Float -> LuaValue.valueOf(value.toDouble())
        is Double -> LuaValue.valueOf(value)
        is String -> LuaValue.valueOf(value)
        is Boolean -> LuaValue.valueOf(value)
        else -> LuaValue.NIL
    }

    private fun installApi() {
        val game = LuaTable()
        game.set("id", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue {
                val name = arg.checkjstring()
                val ids = api.ids(name)
                // Names are what the hierarchy shows; ids are what the API takes. Guessing between same-named
                // objects would move either of them, so the author renames first.
                if (ids.size > 1) throw LuaError("Several objects are named '$name'; rename all but one")
                return ids.firstOrNull()?.let { LuaValue.valueOf(it) } ?: LuaValue.NIL
            }
        })
        game.set("position", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue = point(api.position(arg.checkjstring()))
        })
        game.set("move", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val id = args.checkjstring(1)
                val point = api.position(id) ?: return LuaValue.FALSE
                return LuaValue.valueOf(api.setPosition(id,
                    finite(args.checkdouble(2), "dx").let { point.x + it },
                    finite(args.checkdouble(3), "dy").let { point.y + it }))
            }
        })
        game.set("set_position", object : VarArgFunction() {
            override fun invoke(args: Varargs) = LuaValue.valueOf(api.setPosition(args.checkjstring(1),
                finite(args.checkdouble(2), "x"), finite(args.checkdouble(3), "y")))
        })
        game.set("set_visible", object : VarArgFunction() {
            override fun invoke(args: Varargs) = LuaValue.valueOf(api.setVisible(args.checkjstring(1), args.checkboolean(2)))
        })
        game.set("message", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue { api.message(arg.checkjstring().take(48)); return LuaValue.NIL }
        })
        game.set("log", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue { api.log(arg.tojstring().take(240)); return LuaValue.NIL }
        })
        game.set("rotation", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue = api.rotation(arg.checkjstring())?.let { LuaValue.valueOf(it.toDouble()) } ?: LuaValue.NIL
        })
        game.set("set_rotation", object : VarArgFunction() {
            override fun invoke(args: Varargs) = LuaValue.valueOf(api.setRotation(args.checkjstring(1), finite(args.checkdouble(2), "rotation")))
        })
        game.set("velocity", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue = point(api.velocity(arg.checkjstring()))
        })
        game.set("set_velocity", object : VarArgFunction() {
            override fun invoke(args: Varargs) = LuaValue.valueOf(api.setVelocity(args.checkjstring(1),
                finite(args.checkdouble(2), "vx"), finite(args.checkdouble(3), "vy")))
        })
        game.set("apply_force", object : VarArgFunction() {
            override fun invoke(args: Varargs) = LuaValue.valueOf(api.applyForce(args.checkjstring(1),
                finite(args.checkdouble(2), "fx"), finite(args.checkdouble(3), "fy")))
        })
        game.set("apply_impulse", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue {
                val id = args.checkjstring(1)
                val x = finite(args.checkdouble(2), "ix"); val y = finite(args.checkdouble(3), "iy")
                if (args.narg() >= 5) return LuaValue.valueOf(api.applyImpulse(id, x, y, finite(args.checkdouble(4), "x"), finite(args.checkdouble(5), "y")))
                val at = api.position(id) ?: return LuaValue.FALSE
                return LuaValue.valueOf(api.applyImpulse(id, x, y, at.x, at.y))
            }
        })
        game.set("camera_shake", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue {
                api.shakeCamera(finite(args.checkdouble(1), "strength").coerceIn(0f, 240f), finite(args.checkdouble(2), "seconds").coerceIn(0f, 4f))
                return LuaValue.TRUE
            }
        })
        game.set("camera_zoom", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue {
                api.zoomCamera(finite(args.checkdouble(1), "zoom").coerceIn(.5f, 3f), finite(args.checkdouble(2), "seconds").coerceIn(0f, 8f))
                return LuaValue.TRUE
            }
        })
        game.set("path", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue {
                val route = api.path(Point(finite(args.checkdouble(1), "x"), finite(args.checkdouble(2), "y")),
                    Point(finite(args.checkdouble(3), "x"), finite(args.checkdouble(4), "y")))
                if (route.isEmpty()) return LuaValue.NIL
                val list = LuaTable()
                route.forEachIndexed { i, p -> list.set(i + 1, point(p)) }
                return list
            }
        })
        game.set("ray", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue {
                val hit = api.ray(Point(finite(args.checkdouble(1), "x"), finite(args.checkdouble(2), "y")),
                    Point(finite(args.checkdouble(3), "x"), finite(args.checkdouble(4), "y"))) ?: return LuaValue.NIL
                return table("id", hit.id, "x", hit.point.x, "y", hit.point.y, "nx", hit.normal.x, "ny", hit.normal.y, "fraction", hit.fraction)
            }
        })
        game.set("burst", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue = LuaValue.valueOf(api.burst(args.checkjstring(1),
                Point(finite(args.checkdouble(2), "x"), finite(args.checkdouble(3), "y")), args.checkint(4).coerceIn(1, 64)))
        })
        game.set("instantiate", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue = api.instantiate(args.checkjstring(1),
                finite(args.checkdouble(2), "x"), finite(args.checkdouble(3), "y"))?.let { LuaValue.valueOf(it) } ?: LuaValue.NIL
        })
        game.set("destroy", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue = LuaValue.valueOf(api.destroy(arg.checkjstring()))
        })
        game.set("time", object : ZeroArgFunction() {
            override fun call(): LuaValue = LuaValue.valueOf(api.time())
        })
        game.set("score", object : ZeroArgFunction() {
            override fun call(): LuaValue = LuaValue.valueOf(api.score())
        })
        game.set("player", object : ZeroArgFunction() {
            override fun call(): LuaValue = point(api.playerPosition())
        })
        game.set("sound", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue = LuaValue.valueOf(api.sound(args.checkjstring(1).take(128),
                finite(args.checkdouble(2), "volume").coerceIn(0f, 1f)))
        })
        game.set("tween", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue {
                val target = args.checkjstring(1)
                val property = Tweens.Property.fromKey(args.checkjstring(2)) ?: throw LuaError("Unknown tween property '${args.checkjstring(2)}'")
                val to = finite(args.checkdouble(3), "to")
                val duration = finite(args.checkdouble(4), "duration").coerceIn(1f / 120f, Tweens.MAX_DURATION)
                val ease = if (args.narg() >= 5 && !args.isnil(5)) Ease.fromKey(args.checkjstring(5)) ?: throw LuaError("Unknown easing '${args.checkjstring(5)}'") else Ease.IN_OUT_QUAD
                val loops = if (args.narg() >= 6 && !args.isnil(6)) args.checkint(6).coerceIn(1, Tweens.MAX_LOOPS) else 1
                val yoyo = args.narg() >= 7 && !args.isnil(7) && args.checkboolean(7)
                val delay = if (args.narg() >= 8 && !args.isnil(8)) finite(args.checkdouble(8), "delay").coerceIn(0f, Tweens.MAX_DURATION) else 0f
                val onDone = args.narg() >= 9 && !args.isnil(9) && args.arg(9).isfunction()
                val from = api.tweenValue(target, property) ?: channelStart(target, property) ?: return LuaValue.NIL
                val handle = api.tween(target, property, from, to, duration, ease, loops, yoyo, delay) ?: return LuaValue.NIL
                if (onDone) { if (completions.size >= MAX_HANDLERS) completions.remove(completions.keys.first()); completions[handle] = args.arg(9) }
                return LuaValue.valueOf(handle)
            }
        })
        game.set("cancel_tween", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue {
                val handle = args.checkint(1)
                completions.remove(handle)
                return LuaValue.valueOf(api.cancelTween(handle))
            }
        })
        game.set("cancel_tweens", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue {
                val handles = api.cancelTweens(arg.checkjstring())
                completions.keys.removeAll { it in handles }
                return LuaValue.valueOf(handles.size)
            }
        })
        game.set("after", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue = addTimer(finite(args.checkdouble(1), "seconds").coerceIn(1f / 120f, 600f), 0f, args.checkfunction(2))
        })
        game.set("every", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue {
                val interval = finite(args.checkdouble(1), "seconds").coerceIn(1f / 120f, 600f)
                return addTimer(interval, interval, args.checkfunction(2))
            }
        })
        game.set("cancel_timer", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue = LuaValue.valueOf(cancelTimer(arg.checkint(1)))
        })
        game.set("on_enter", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue { register(onEnter, args.checkjstring(1), args.checkfunction(2)); return LuaValue.TRUE }
        })
        game.set("on_leave", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue { register(onLeave, args.checkjstring(1), args.checkfunction(2)); return LuaValue.TRUE }
        })
        globals.set("game", game)

        val save = LuaTable()
        // A key that was never saved reads as 0, false or the empty string, as it does in Kotlin, so counting
        // needs no guard; `save.has` is what tells a saved value apart from that default.
        save.set("number", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue = LuaValue.valueOf((api.saveNumber(saveKey(arg)) ?: 0f).toDouble())
        })
        save.set("flag", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue = LuaValue.valueOf(api.saveFlag(saveKey(arg)) ?: false)
        })
        save.set("text", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue = LuaValue.valueOf(api.saveText(saveKey(arg)) ?: "")
        })
        save.set("set_number", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue = LuaValue.valueOf(api.saveNumber(saveKey(args), finite(args.checkdouble(2), "value")))
        })
        save.set("set_flag", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue = LuaValue.valueOf(api.saveFlag(saveKey(args), args.checkboolean(2)))
        })
        save.set("set_text", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue = LuaValue.valueOf(api.saveText(saveKey(args), args.checkjstring(2).take(256)))
        })
        save.set("erase", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue = LuaValue.valueOf(api.saveErase(saveKey(arg)))
        })
        save.set("has", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue = LuaValue.valueOf(api.saveHas(saveKey(arg)))
        })
        globals.set("save", save)
    }

    private fun saveKey(args: Varargs) = args.checkjstring(1).let { key ->
        if (!dev.first2d.engine.save.SaveData.isValidKey(key)) throw LuaError("Save keys use 1–32 lower-case letters, digits or underscores") else key
    }

    private fun channelStart(target: String, property: Tweens.Property): Float? = when (property) {
        Tweens.Property.X -> api.position(target)?.x
        Tweens.Property.Y -> api.position(target)?.y
        Tweens.Property.ROTATION -> api.rotation(target)
        else -> 1f
    }

    private fun addTimer(seconds: Float, interval: Float, callback: LuaValue): LuaValue {
        if (timers.size >= MAX_TIMERS) return LuaValue.NIL
        val timer = Timer(++serial, interval, callback)
        timer.due = (clock.toFloat()) + seconds
        timers += timer
        return LuaValue.valueOf(timer.id)
    }

    private fun register(where: MutableMap<String, MutableList<LuaValue>>, id: String, callback: LuaValue) {
        if (handlerCount >= MAX_HANDLERS) throw LuaError("Too many touch handlers")
        where.getOrPut(id) { ArrayList(4) } += callback
    }

    private fun finite(value: Double, label: String): Float {
        require(value.isFinite() && value in -15_360.0..15_360.0) { "Invalid $label value." }
        return value.toFloat()
    }

    private object NoopApi : LuaGameApi {
        override fun position(id: String) = null
        override fun setPosition(id: String, x: Float, y: Float) = false
        override fun setVisible(id: String, visible: Boolean) = false
        override fun message(text: String) = Unit
        override fun log(text: String) = Unit
    }
}
