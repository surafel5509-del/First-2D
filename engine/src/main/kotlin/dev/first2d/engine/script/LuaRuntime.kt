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

    /** `on_update(dt)` is optional and runs synchronously inside the engine fixed step. */
    fun update(dt: Float): LuaResult {
        if (!started) return LuaResult(false, "Call start before update.")
        require(dt > 0f && dt.isFinite())
        return execute { callback("on_update", LuaValue.valueOf(dt.toDouble())) }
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
