package dev.first2d.editor.scene

import dev.first2d.engine.behaviour.Behaviour
import dev.first2d.engine.core.Point
import dev.first2d.engine.scene.*
import dev.first2d.engine.script.Link
import dev.first2d.engine.script.Command
import dev.first2d.engine.script.Signal
import dev.first2d.engine.sprite.Sprite
import dev.first2d.projects.*
import java.util.UUID

/** Discrete immutable snapshots. In-progress touches are overlays, never history or autosave entries. */
internal class EditSession(initial: Project, private val changed: (Project) -> Unit) {
    private data class Snapshot(val project: Project, val selected: String?)
    private val past = ArrayDeque<Snapshot>()
    private val future = ArrayDeque<Snapshot>()
    private var state = Snapshot(initial, initial.scene.objects.firstOrNull { it.role == Role.PLAYER }?.id)
    val project get() = state.project
    val scene get() = project.scene
    val selected get() = scene.objects.find { it.id == state.selected }
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    private fun restore(snapshot: Snapshot) {
        state = snapshot.copy(project = snapshot.project.copy(modified = System.currentTimeMillis()))
        changed(project)
    }
    private fun commit(next: Project, selection: String? = state.selected) {
        if (next == project) return
        past.addLast(state)
        if (past.size > 60) past.removeFirst()
        future.clear()
        restore(Snapshot(next, selection))
    }
    fun undo() { if (canUndo) { future.addLast(state); restore(past.removeLast()) } }
    fun redo() { if (canRedo) { past.addLast(state); restore(future.removeLast()) } }
    fun select(id: String?) { state = state.copy(selected = id) }
    fun update(next: GameObject) {
        commit(project.replace(scene.copy(objects = scene.objects.map { if (it.id == next.id) next else it })))
    }

    /** Replaces every behaviour of the selected object. The scene rejects duplicates and bad data. */
    fun behaviours(next: List<Behaviour>) { selected?.let { update(it.copy(behaviours = next)) } }

    /**
     * Attaches the selected object to [id], or makes it a root when null. The object stays exactly
     * where it appears: its transform becomes an offset from the new parent's pivot.
     */
    fun parent(id: String?) {
        val obj = selected ?: return
        val candidate = id?.let { scene.objectById(it) }
        require(scene.canParent(obj, candidate)) { "An object cannot be parented to itself or to its own children." }
        require(candidate == null || obj.role != Role.PLAYER) { "The Player must be a root object." }
        val world = scene.worldPose(obj)
        val local = candidate?.let { scene.worldPose(it) }?.let { parent ->
            val offset = (world.position - parent.position).rotated(-parent.rotation)
            world.copy(x = offset.x, y = offset.y, rotation = normalizeRotation(world.rotation - parent.rotation))
        } ?: world
        update(obj.copy(parentId = id, transform = local))
    }

    fun add(item: SpriteItem, at: Point) {
        val role = if (item.role == Role.PLAYER && scene.objects.any { it.role == Role.PLAYER }) Role.DECOR else item.role
        val sprite = if (item.key == "pilot") pilot else Sprite(item.key)
        val obj = GameObject(uniqueName(item.title), Transform(at.x, at.y, item.width, item.height), sprite, role)
        insert(obj)
    }
    private fun uniqueName(base: String): String {
        val names = scene.objects.map { it.name }.toSet()
        if (base !in names) return base
        var n = 2
        while ("$base $n" in names) n++
        return "$base $n"
    }
    private fun insert(obj: GameObject) = commit(project.replace(scene.copy(objects = scene.objects + obj)), obj.id)

    fun duplicate() {
        val obj = selected ?: return
        val t = obj.transform
        // A child stays under the same parent, so its offset is simply shifted inside that parent.
        val moved = if (obj.parentId == null) t.copy(x = (t.x + 32).coerceAtMost(scene.world.bounds.w), y = (t.y + 32).coerceAtMost(scene.world.bounds.h))
            else t.copy(x = t.x + 32, y = t.y + 32)
        insert(obj.copy(id = UUID.randomUUID().toString(), name = uniqueName(obj.name), transform = moved,
            role = if (obj.role == Role.PLAYER) Role.DECOR else obj.role))
    }
    fun remove() {
        val obj = selected ?: return
        // Children keep their place on screen: they become roots at their current world placement.
        val orphans = scene.objects.filter { it.parentId == obj.id }.associate { it.id to scene.worldPose(it) }
        commit(project.replace(scene.copy(
            objects = scene.objects.filter { it.id != obj.id }.map { orphans[it.id]?.let { pose -> it.copy(parentId = null, transform = pose) } ?: it },
            signals = scene.signals.filterNot { it.refersTo(obj.id) })), null)
    }
    fun role(newRole: Role) {
        val obj = selected ?: return
        require(newRole != Role.PLAYER || obj.parentId == null) { "The Player must be a root object. Detach it from its parent first." }
        val changed = scene.objects.map {
            when {
                it.id == obj.id -> it.copy(role = newRole)
                it.role == Role.PLAYER && newRole == Role.PLAYER -> it.copy(role = Role.DECOR)
                else -> it
            }
        }
        commit(project.replace(scene.copy(objects = changed)))
    }
    fun reorder(front: Boolean) {
        val obj = selected ?: return
        val list = scene.objects - obj
        commit(project.replace(scene.copy(objects = if (front) list + obj else listOf(obj) + list)))
    }
    fun makePrefab(name: String) {
        val obj = selected ?: return
        require(project.prefabs.none { it.name.equals(name, true) }) { "A prefab with that name already exists." }
        val recipe = Prefab(name, obj.asPrototype())
        val linked = obj.copy(prefabId = recipe.id)
        val edited = scene.copy(objects = scene.objects.map { if (it.id == obj.id) linked else it })
        commit(project.copy(prefabs = project.prefabs + recipe).replace(edited))
    }
    fun placePrefab(recipe: Prefab, point: Point) {
        val obj = recipe.place(point, uniqueName(recipe.name))
        require(obj.role != Role.PLAYER || scene.objects.none { it.role == Role.PLAYER }) {
            "This level already has a Player. Change its role first."
        }
        insert(obj)
    }
    fun removePrefab(recipe: Prefab) {
        val scenes = project.scenes.map { level -> level.copy(objects = level.objects.map {
            if (it.prefabId == recipe.id) it.copy(prefabId = null) else it
        }) }
        commit(project.copy(prefabs = project.prefabs - recipe, scenes = scenes))
    }
    fun detach() { selected?.let { update(it.copy(prefabId = null)) } }
    fun revert(recipe: Prefab) {
        val obj = selected ?: return
        require(recipe.prototype.role != Role.PLAYER || scene.objects.none { it.role == Role.PLAYER && it.id != obj.id }) {
            "Cannot create two players in this scene."
        }
        update(recipe.synchronize(obj))
    }
    fun publish(recipe: Prefab) {
        val obj = selected ?: return
        require(obj.prefabId == recipe.id)
        val next = recipe.copy(prototype = obj.asPrototype())
        val scenes = project.scenes.map { level ->
            val objects = level.objects.map { if (it.prefabId == recipe.id) next.synchronize(it) else it }
            require(objects.count { it.role == Role.PLAYER } <= 1) { "${level.name} would have two players." }
            level.copy(objects = objects)
        }
        commit(project.copy(scenes = scenes, prefabs = project.prefabs.map { if (it.id == recipe.id) next else it }))
    }
    fun signals(next: List<Signal>) = commit(project.replace(scene.copy(signals = next)))
    fun script(links: List<Link>) = commit(project.replace(scene.copy(script = links)))
    fun luaScript(source: String) = commit(project.replace(scene.copy(luaScript = source)))
    fun lighting(ambient: Float, lights: List<PointLight>) = commit(project.replace(scene.copy(ambientLight = ambient, lights = lights)))
    fun reuseScript() = commit(project.copy(scenes = project.scenes.map { it.copy(script = scene.script) }))
    fun configure(config: GameConfig) = commit(project.copy(config = config))
    fun addSound(sound: SoundAsset) = commit(project.copy(sounds = project.sounds + sound))
    fun removeSound(sound: SoundAsset) = commit(project.copy(sounds = project.sounds - sound))
    fun updateSound(sound: SoundAsset) = commit(project.copy(sounds = project.sounds.map {
        when {
            it.id == sound.id -> sound
            it.cue == sound.cue -> it.copy(cue = dev.first2d.engine.audio.Cue.NONE)
            else -> it
        }
    }))
    fun addImage(image: ImageAsset) = commit(project.copy(images = project.images + image))
    fun renameImage(image: ImageAsset, name: String) {
        commit(project.copy(images = project.images.map { if (it.id == image.id) image.copy(name = name) else it }))
    }
    fun removeImage(image: ImageAsset) {
        require(!project.usesImage(image.id)) { "Image is in use." }
        commit(project.copy(images = project.images - image,
            config = project.config?.let { if (it.icon == image.id) it.copy(icon = null) else it }))
    }
    fun paint(map: dev.first2d.engine.tile.TileMap) = commit(project.replace(scene.copy(tiles = map)))
    fun configureWorld(next: World) {
        require(scene.tiles.fits(next.bounds)) { "Erase terrain outside the new world before shrinking it." }
        require(scene.objects.all { it.transform.x <= next.width && it.transform.y <= next.height }) {
            "Move objects inside the new world before shrinking it."
        }
        commit(project.replace(scene.copy(world = next)))
    }
    fun backdrop(value: Backdrop) = commit(project.replace(scene.copy(backdrop = value)))
    fun switch(id: String) = commit(project.copy(active = id), null)
    fun renameScene(name: String) = commit(project.replace(scene.copy(name = name)))
    fun addScene(name: String, copyCurrent: Boolean) {
        val id = UUID.randomUUID().toString()
        val added = if (copyCurrent) scene.copy(name = name, id = id, signals = scene.signals.map {
            if (it.command == Command.LOAD && it.value == scene.id) it.copy(value = id) else it
        }) else Scene(name, id = id)
        commit(project.copy(scenes = project.scenes + added, active = added.id), null)
    }
    fun removeScene() {
        val list = (project.scenes - scene).map { level ->
            level.copy(signals = level.signals.filterNot { it.command == Command.LOAD && it.value == scene.id })
        }
        if (list.isNotEmpty()) commit(project.copy(scenes = list, active = list.first().id), null)
    }
}
