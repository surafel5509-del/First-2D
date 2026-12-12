package io.first2d.editor.model

import io.first2d.engine.*
import io.first2d.project.Codec
import io.first2d.project.Validation

/** Transactions snapshot data, not GL objects. Drag updates share one transaction. */
class Document(initial: Project) {
    private data class Snapshot(val data: String, val scene: Int, val ids: List<Int>) {
        /** UTF-8 size, not character count: the history budget is about memory, and they differ. */
        val bytes: Int by lazy { data.toByteArray().size }
    }
    private val undo = ArrayDeque<Snapshot>()
    private val redo = ArrayDeque<Snapshot>()
    private var transaction: Snapshot? = null
    private var clipboard = listOf<Entity>()
    var project = initial
        private set
    var index = project.start
        private set
    val scene get() = project.scenes[index]
    var world = World(scene)
        private set
    val selected = linkedSetOf<Int>()
    val primary: Entity? get() = selected.lastOrNull()?.let { world[it] }
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()
    val canPaste get() = clipboard.isNotEmpty()
    val editing get() = transaction != null
    var dirty = false
        private set
    var version = 0
        private set

    init { defaultSelection() }

    private fun defaultSelection() {
        selected.clear()
        scene.entities.firstOrNull { it.sprite != null && !it.locked }?.let { selected += it.id }
    }

    fun saved() { dirty = false }
    fun select(id: Int, toggle: Boolean = false) {
        if (!toggle) selected.clear()
        if (world[id] != null && !selected.add(id)) selected.remove(id)
    }
    fun switchScene(next: Int) {
        require(next in project.scenes.indices)
        index = next
        world = World(scene)
        defaultSelection()
    }
    private fun snapshot() = Snapshot(Codec.encode(project), index, selected.toList())
    private fun restore(s: Snapshot) {
        project = Codec.decode(s.data)
        switchScene(s.scene)
        selected.clear(); selected.addAll(s.ids)
    }
    private fun changed() { version++; dirty = true }
    fun begin() {
        check(!editing) { "Already editing" }
        transaction = snapshot()
    }
    fun cancel() {
        transaction?.let(::restore)
        transaction = null
    }
    fun finish() {
        val before = transaction ?: return
        try {
            Validation.project(project)
            world = World(scene)
            selected.removeAll { world[it] == null }
            val after = Codec.encode(project)
            require(after.toByteArray().size <= Codec.MAX_DOCUMENT_BYTES) { "Document too large" }
            if (before.data != after) {
                undo.addLast(before)
                while (undo.size > 1 && (undo.size > 64 || undo.sumOf { it.bytes } > MAX_HISTORY_BYTES)) undo.removeFirst()
                redo.clear()
                changed()
            }
            transaction = null
        } catch (ex: Exception) { cancel(); throw ex }
    }
    fun edit(action: () -> Unit) {
        begin()
        try { action(); finish() } catch (ex: Exception) { cancel(); throw ex }
    }
    private fun travel(from: ArrayDeque<Snapshot>, to: ArrayDeque<Snapshot>) {
        if (from.isEmpty() || editing) return
        to.addLast(snapshot()); restore(from.removeLast()); changed()
    }
    fun undo() = travel(undo, redo)
    fun redo() = travel(redo, undo)

    fun addScene(name: String, duplicate: Boolean = false) = edit {
        val newScene = if (duplicate) Codec.read(Scene::class.java, Codec.encode(scene)) else Scene()
        newScene.name = name
        project.scenes.add(newScene)
        switchScene(project.scenes.lastIndex)
    }
    fun add(name: String, configure: Entity.() -> Unit = {}) = edit {
        val entity = scene.add(name).apply(configure)
        selected.clear(); selected.add(entity.id)
    }
    fun copy() { clipboard = selected.mapNotNull { world[it]?.let(Codec::copy) } }
    fun paste() {
        if (!canPaste) return
        edit {
            selected.clear()
            val base = scene.nextId()
            val mapping = clipboard.mapIndexed { i, e -> e.id to (base + i) }.toMap()
            for (item in clipboard) {
                val e = Codec.copy(item)
                e.id = mapping.getValue(item.id)
                e.name += " copy"
                e.transform.x += 24f; e.transform.y -= 24f
                e.camera?.let { c -> c.follow = mapping[c.follow] ?: 0 }
                e.widget?.let { w -> w.parent = mapping[w.parent] ?: 0 }
                e.joint?.let { joint ->
                    val other = mapping[joint.other]
                    if (other == null) e.joint = null else joint.other = other
                }
                scene.entities.add(e); selected.add(e.id)
            }
        }
    }
    fun duplicate() { copy(); paste() }
    fun delete() = edit {
        scene.entities.removeAll { it.id in selected }
        for (e in scene.entities) {
            if (e.camera?.follow in selected) e.camera?.follow = 0
            if (e.widget?.parent in selected) e.widget?.parent = 0
            if (e.joint?.other in selected) e.joint = null
        }
        selected.clear()
    }
    fun group(name: String) = edit { for (id in selected) world[id]?.group = name }

    companion object {
        /** Undo holds at most this much encoded project text, measured in UTF-8 bytes. */
        const val MAX_HISTORY_BYTES = 8_000_000
        const val MAX_HISTORY_STEPS = 64
    }
}
