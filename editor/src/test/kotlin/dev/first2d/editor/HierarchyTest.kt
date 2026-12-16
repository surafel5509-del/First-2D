package dev.first2d.editor

import dev.first2d.editor.scene.EditSession
import dev.first2d.editor.scene.Viewport
import dev.first2d.engine.behaviour.Light
import dev.first2d.engine.behaviour.Text
import dev.first2d.engine.core.Point
import dev.first2d.engine.scene.*
import dev.first2d.projects.Template
import dev.first2d.runtime.Drag
import kotlin.test.*

class HierarchyTest {
    private val session = EditSession(Template.FOREST.create("Forest")) {}
    private val platform get() = session.scene.objects.first { it.name == "Platform 2" }
    private val gem get() = session.scene.objects.first { it.name == "Gem 1" }

    private fun assertPose(expected: Transform, actual: Transform, tolerance: Float = .001f) {
        assertEquals(expected.x, actual.x, tolerance); assertEquals(expected.y, actual.y, tolerance)
        assertEquals(expected.rotation, actual.rotation, tolerance)
        assertEquals(expected.width, actual.width); assertEquals(expected.height, actual.height)
    }

    @Test fun parentingKeepsTheObjectWhereItAppears() {
        val platform = platform
        val tilted = platform.copy(transform = Transform(384f, 360f, 160f, 48f, 90f))
        session.update(tilted)
        val world = Transform(400f, 300f, 32f, 32f, 30f)
        session.select(gem.id); session.update(session.selected!!.copy(transform = world))
        session.parent(platform.id)
        val child = session.selected!!
        assertEquals(platform.id, child.parentId)
        // An offset from the parent's pivot along its own axes: rotated 90°, its x axis runs down the screen.
        assertPose(Transform(-60f, -16f, 32f, 32f, 300f), child.transform)
        assertPose(world, session.scene.worldPose(child))
        assertEquals(1, session.scene.depthOf(child)); assertEquals(0, session.scene.depthOf(platform))
        assertFailsWith<IllegalArgumentException> { session.parent(child.id) }
        session.select(platform.id)
        assertFailsWith<IllegalArgumentException> { session.parent(gem.id) }
        assertEquals(tilted, session.selected)
        session.select(gem.id); session.parent(null)
        assertPose(world, session.selected!!.transform)
        assertNull(session.selected!!.parentId)
        assertEquals(0, session.scene.depthOf(session.selected!!))
    }

    @Test fun removingAParentLeavesItsChildrenInPlace() {
        val platform = platform
        val gem = gem
        session.select(gem.id); session.parent(platform.id)
        val placed = session.scene.worldPose(session.selected!!)
        session.select(platform.id); session.remove()
        val orphan = session.scene.objects.first { it.id == gem.id }
        assertNull(orphan.parentId)
        assertPose(placed, orphan.transform)
        assertFalse(session.scene.objects.any { it.id == platform.id })
        assertNull(session.selected)
        session.undo()
        assertEquals(platform, session.scene.objects.first { it.id == platform.id })
        assertEquals(platform.id, session.scene.objects.first { it.id == gem.id }.parentId)
    }

    @Test fun duplicatingAChildKeepsItUnderTheSameParent() {
        val platform = platform
        session.select(gem.id); session.parent(platform.id)
        val count = session.scene.objects.size
        val child = session.selected!!
        session.duplicate()
        assertEquals(count + 1, session.scene.objects.size)
        assertEquals(platform.id, session.selected!!.parentId)
        assertEquals("Gem 1 2", session.selected!!.name)
        assertPose(child.transform.copy(x = child.transform.x + 32f, y = child.transform.y + 32f), session.selected!!.transform)
        // Roots are still kept inside the level; an offset has no edge to run into.
        session.update(session.selected!!.copy(parentId = null, transform = Transform(950f, 530f, 32f, 32f)))
        session.duplicate()
        assertNull(session.selected!!.parentId)
        assertPose(Transform(960f, 540f, 32f, 32f), session.selected!!.transform)
    }

    @Test fun thePlayerStaysARoot() {
        val platform = platform
        session.select(gem.id); session.parent(platform.id)
        val error = assertFailsWith<IllegalArgumentException> { session.role(Role.PLAYER) }
        assertEquals("The Player must be a root object. Detach it from its parent first.", error.message)
        assertEquals(Role.PICKUP, session.selected!!.role)
        val player = session.scene.objects.first { it.role == Role.PLAYER }
        session.select(player.id)
        assertEquals("The Player must be a root object.", assertFailsWith<IllegalArgumentException> { session.parent(platform.id) }.message)
        assertNull(session.selected!!.parentId)
        assertEquals(player, session.selected)
        session.select(gem.id); session.parent(null); session.role(Role.PLAYER)
        assertEquals(Role.PLAYER, session.selected!!.role)
        assertEquals(Role.DECOR, session.scene.objects.first { it.id == player.id }.role)
    }

    @Test fun behavioursAreReplacedAsOneValidatedEdit() {
        val player = session.selected!!
        session.behaviours(listOf(Text("Hello"), Light()))
        assertEquals(listOf(Text("Hello"), Light()), session.selected!!.behaviours)
        val before = session.project
        val error = assertFailsWith<IllegalArgumentException> { session.behaviours(listOf(Light(), Light(radius = 300f))) }
        assertEquals("Player: attach each behaviour kind at most once (8 total).", error.message)
        assertEquals(before, session.project)
        session.undo()
        assertEquals(player, session.selected)
        assertFalse(session.canUndo)
    }

    @Test fun draggingAChildEditsItsOffsetInsideItsParent() = StudioHarness().use { rig ->
        val view = Viewport(session, rig.studio.prefs)
        session.update(platform.copy(transform = Transform(384f, 360f, 160f, 48f, 90f)))
        session.select(gem.id); session.update(session.selected!!.copy(transform = Transform(400f, 300f, 32f, 32f)))
        session.parent(platform.id)
        val screen = view.camera.screen(session.scene.worldPose(session.selected!!).position)
        view.drag(screen, screen + Point(0f, 32f), Drag.DROP)
        val moved = session.selected!!
        assertEquals(platform.id, moved.parentId)
        // Thirty-two units down on screen is thirty-two units along the parent's turned x axis.
        assertPose(Transform(400f, 332f, 32f, 32f), session.scene.worldPose(moved))
        assertPose(Transform(-28f, -16f, 32f, 32f, 270f), moved.transform)
    }

    @Test fun aDraggedParentCarriesItsChildrenOnScreen() = StudioHarness(1120, 630).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest")
        val workspace = studio.workspace!!
        val session = workspace.session
        val platform = session.scene.objects.first { it.name == "Platform 2" }
        val gemId = session.scene.objects.first { it.name == "Gem 1" }.id
        session.select(gemId); session.parent(platform.id)
        session.select(platform.id); draw()
        val scene = session.scene
        val before = workspace.displayPose(scene, scene.objectById(gemId)!!)
        val scale = workspace.viewport.camera.scale
        val start = workspace.viewport.camera.screen(session.scene.worldPose(session.selected!!).position)
        studio.down(0, start.x, start.y); studio.move(0, start.x + 40, start.y - 20); draw()
        assertNotNull(workspace.viewport.preview)
        val during = workspace.displayPose(scene, scene.objectById(gemId)!!)
        assertPose(before.copy(x = before.x + 40f / scale, y = before.y - 20f / scale), during, .01f)
        // Dropping commits the move, which replaces the scene: read the committed one.
        studio.up(0, start.x + 40, start.y - 20); draw()
        assertNull(workspace.viewport.preview)
        val committed = session.scene
        assertPose(during, workspace.displayPose(committed, committed.objectById(gemId)!!), .01f)
    } }
}
