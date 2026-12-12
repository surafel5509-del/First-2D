package io.first2d.engine

/** Source rectangles in top-left image coordinates. Zero-sized default draws the full texture. */
class Frame(
    var name: String = "frame",
    var x: Int = 0,
    var y: Int = 0,
    var w: Int = 0,
    var h: Int = 0,
    var event: String = ""
)

enum class Easing { LINEAR, STEP, SMOOTH, EASE_IN, EASE_OUT }

/** Local offsets from the base transform. */
class Keyframe(var time: Float = 0f, var x: Float = 0f, var y: Float = 0f) {
    var rotation = 0f
    var scale = 1f
    var ease = Easing.LINEAR
}

class Clip(var name: String = "Idle") {
    var frames = arrayListOf<Frame>()
    var keys = arrayListOf<Keyframe>()
    var fps = 8f
    var loop = true
    var next = ""
    var blend = 0f
}

/** Editor data plus the runtime cursor. Both serialize, so a resumed save keeps its frame. */
class Animator {
    var clips = arrayListOf(Clip())
    var start = 0
    var frame = 0
    var elapsed = 0f
    var playing = true

    fun play(name: String, restart: Boolean = false): Boolean {
        val next = clips.indexOfFirst { it.name == name }
        if (next < 0) return false
        if (next != start || restart) { start = next; frame = 0; elapsed = 0f; playing = true }
        return true
    }
}

/** One entity per layer. Row-major from bottom left. Zero is empty, tile IDs start at one. */
class TileLayer(var columns: Int = 30, var rows: Int = 17, var size: Int = 32) {
    var image = ""
    var cells = IntArray(columns * rows)
    var solid = false
    var auto = false // 16 consecutive edge variants per terrain (N,E,S,W)
    var animated = 0 // start ID, zero disables
    var count = 1
    var fps = 6f
}
