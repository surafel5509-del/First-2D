package dev.first2d.engine.script

import dev.first2d.engine.core.Point
import org.luaj.vm2.*
import org.luaj.vm2.compiler.LuaC
import org.luaj.vm2.lib.*

/** Narrow, deterministic bridge from an untrusted Lua chunk to game-owned runtime state. */
interface LuaGameApi {
    fun position(id: String): Point?
    fun setPosition(id: String, x: Float, y: Float): Boolean
    fun setVisible(id: String, visible: Boolean): Boolean
    fun message(text: String)
    fun log(text: String)
    // Optional modern engine extensions (default no-ops preserve backwards compatibility)
    fun isInputHeld(action: String): Boolean = false
    fun emitParticles(kind: String, x: Float, y: Float, count: Int): Boolean = false
    fun playSound(cue: String): Boolean = false
    fun score(): Int = 0
    fun total(): Int = 0
    fun elapsedSeconds(): Float = 0f
    fun switchScene(name: String): Boolean = false
    fun findObject(query: String): String? = null
    fun raycast(x1: Float, y1: Float, x2: Float, y2: Float): Map<String, Any>? = null
}

data class LuaResult(val success: Boolean, val error: String? = null, val instructions: Int = 0)

/**
 * Lua 5.2-compatible sandbox backed by LuaJ's portable core interpreter. No Java bridge, package
 * loader, filesystem, OS, debug, coroutine, or dynamic code loaders are exposed. Every callback is
 * instruction-budgeted; API access is explicit, ID-based, validated and owned by the host.
 */
class LuaScriptRuntime(
    source: String,
    private val api: LuaGameApi,
    private val instructionBudget: Int = 50_000,
) {
    companion object {
        const val MAX_SOURCE_CHARS = 65_536
        private const val HOOK_INTERVAL = 100
        fun validate(source: String) {
            require(source.length <= MAX_SOURCE_CHARS) { "Lua script exceeds 64 KiB." }
            runtime(source, NoopApi, 10_000)
        }
        private fun runtime(source: String, api: LuaGameApi, budget: Int) = LuaScriptRuntime(source, api, budget)
    }

    private val globals: Globals
    private val program: LuaValue
    private val variables = mutableMapOf<String, String>()
    private data class ScheduledTimer(var remaining: Float, val callbackName: String)
    private val timers = mutableListOf<ScheduledTimer>()
    private var used = 0
    private var started = false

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

    /** `on_update(dt)` is optional and runs synchronously inside the engine fixed step, along with timers. */
    fun update(dt: Float): LuaResult {
        if (!started) return LuaResult(false, "Call start before update.")
        require(dt > 0f && dt.isFinite())
        return execute {
            val due = mutableListOf<String>()
            val iter = timers.iterator()
            while (iter.hasNext()) {
                val t = iter.next()
                t.remaining -= dt
                if (t.remaining <= 0f) {
                    due += t.callbackName
                    iter.remove()
                }
            }
            for (fn in due) callback(fn)
            callback("on_update", LuaValue.valueOf(dt.toDouble()))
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

    private fun installApi() {
        val game = LuaTable()
        game.set("position", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue {
                val point = api.position(arg.checkjstring()) ?: return LuaValue.NIL
                return LuaTable().apply { set("x", point.x.toDouble()); set("y", point.y.toDouble()) }
            }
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
        game.set("input", object : OneArgFunction() {
            override fun call(arg: LuaValue) = LuaValue.valueOf(api.isInputHeld(arg.checkjstring()))
        })
        game.set("emit", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs = LuaValue.valueOf(
                api.emitParticles(
                    args.checkjstring(1),
                    finite(args.checkdouble(2), "x"),
                    finite(args.checkdouble(3), "y"),
                    args.optint(4, 10).coerceIn(1, 128),
                )
            )
        })
        game.set("sound", object : OneArgFunction() {
            override fun call(arg: LuaValue) = LuaValue.valueOf(api.playSound(arg.checkjstring()))
        })
        game.set("score", object : ZeroArgFunction() {
            override fun call() = LuaValue.valueOf(api.score())
        })
        game.set("total", object : ZeroArgFunction() {
            override fun call() = LuaValue.valueOf(api.total())
        })
        game.set("time", object : ZeroArgFunction() {
            override fun call() = LuaValue.valueOf(api.elapsedSeconds().toDouble())
        })
        game.set("scene", object : OneArgFunction() {
            override fun call(arg: LuaValue) = LuaValue.valueOf(api.switchScene(arg.checkjstring()))
        })
        game.set("find", object : OneArgFunction() {
            override fun call(arg: LuaValue) = api.findObject(arg.checkjstring())?.let { LuaValue.valueOf(it) } ?: LuaValue.NIL
        })
        game.set("set_var", object : TwoArgFunction() {
            override fun call(k: LuaValue, v: LuaValue): LuaValue {
                val key = k.checkjstring().take(48)
                if (variables.size < 128 || key in variables) variables[key] = v.tojstring().take(240)
                return LuaValue.NIL
            }
        })
        game.set("get_var", object : OneArgFunction() {
            override fun call(k: LuaValue): LuaValue = variables[k.checkjstring()]?.let { LuaValue.valueOf(it) } ?: LuaValue.NIL
        })
        game.set("after", object : TwoArgFunction() {
            override fun call(delay: LuaValue, fn: LuaValue): LuaValue {
                val sec = delay.checkdouble().toFloat()
                val name = fn.checkjstring().take(64)
                if (sec.isFinite() && sec in 0f..3600f && timers.size < 32) {
                    timers += ScheduledTimer(sec, name)
                    return LuaValue.TRUE
                }
                return LuaValue.FALSE
            }
        })
        game.set("raycast", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val hit = api.raycast(
                    finite(args.checkdouble(1), "x1"), finite(args.checkdouble(2), "y1"),
                    finite(args.checkdouble(3), "x2"), finite(args.checkdouble(4), "y2"),
                ) ?: return LuaValue.NIL
                return LuaTable().apply {
                    hit["id"]?.let { set("id", it.toString()) }
                    (hit["x"] as? Number)?.let { set("x", it.toDouble()) }
                    (hit["y"] as? Number)?.let { set("y", it.toDouble()) }
                    (hit["dist"] as? Number)?.let { set("dist", it.toDouble()) }
                }
            }
        })
        globals.set("game", game)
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
