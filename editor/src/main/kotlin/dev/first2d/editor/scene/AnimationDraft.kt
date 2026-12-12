package dev.first2d.editor.scene

import dev.first2d.engine.animation.*

/** Modal working copy. Closing without Apply cannot change either history or project data. */
internal class AnimationDraft(source: SpriteAnimation?) {
    var columns = source?.columns ?: 1
        private set
    var rows = source?.rows ?: 1
        private set
    private val clips = source?.clips?.associateBy { it.motion }?.toMutableMap()
        ?: mutableMapOf(Motion.IDLE to Clip(Motion.IDLE, listOf(0)))
    var default = source?.default ?: Motion.IDLE
    var motion = default
        private set
    val clip get() = clips[motion]
    val frames get() = clip?.frames.orEmpty()
    var cursor = 0
        private set
    var playing = true
        private set
    private var since = System.nanoTime()

    fun index(now: Long) = if (playing) clip?.index((now - since).coerceAtLeast(0L) / 1e9) ?: 0 else cursor
    fun toggle() {
        cursor = index(System.nanoTime())
        playing = !playing
        if (playing) since = System.nanoTime() - cursor * 1_000_000_000L / (clip?.fps ?: 8)
    }
    fun seek(index: Int) { cursor = index; playing = false }
    fun select(value: Motion) {
        motion = value; since = System.nanoTime(); cursor = 0; playing = clip != null
    }
    fun resize(cols: Int, lines: Int) {
        columns = cols; rows = lines
        for ((key, value) in clips.toMap()) {
            val valid = value.frames.filter { it < cols * lines }
            if (valid.isEmpty()) clips.remove(key) else clips[key] = value.copy(frames = valid)
        }
        select(motion)
    }
    fun fps(value: Int) { clip?.let { clips[motion] = it.copy(fps = value) } }
    fun rename(value: String) { clip?.let { clips[motion] = it.copy(name = value) } }
    fun setFrames(next: List<Int>) {
        if (next.isEmpty()) clips.remove(motion)
        else clips[motion] = clip?.copy(frames = next) ?: Clip(motion, next)
        seek(next.lastIndex.coerceAtLeast(0))
    }
    fun animation(): SpriteAnimation? {
        if (clips.isEmpty()) return null
        return SpriteAnimation(columns, rows, clips.values.toList(), if (default in clips) default else clips.keys.first())
    }
}
