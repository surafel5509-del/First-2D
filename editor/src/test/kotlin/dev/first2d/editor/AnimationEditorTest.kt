package dev.first2d.editor

import dev.first2d.engine.animation.Motion
import kotlin.test.*

class AnimationEditorTest {
    @Test fun createsFrameByFrameClipAndPreviewAndUndo() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Animation"); tap("Custom"); tap("Append frame 2"); tap("Append frame 7")
        response = "12"; tap("FPS"); response = "Dash"; tap("Rename clip"); tap("Set default")
        tap("Preview animation"); assertTrue(studio.running); tap("Pause animation"); tap("Apply")
        val animation = store.load().projects.first().scene.objects.last().sprite.animation!!
        val clip = animation.clip(null)
        assertEquals(Motion.CUSTOM, animation.default); assertEquals("Dash", clip.name)
        assertEquals(12, clip.fps); assertEquals(listOf(1, 6), clip.frames)
        tap("Undo"); assertEquals(Motion.IDLE, studio.workspace!!.session.selected!!.sprite.animation!!.default)
    } }
    @Test fun importGridAndDiscardDraft() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Neon Dash"); tap("Assets"); tap("Import image"); tap("Add to scene"); tap("Animation")
        response = "4"; tap("Columns"); response = "2"; tap("Rows"); tap("Fill grid"); tap("Remove frame"); tap("Apply")
        val sprite = studio.workspace!!.session.selected!!.sprite
        assertEquals(7, sprite.animation!!.clip(null).frames.size)
        tap("Animation"); tap("Remove frame"); tap("Close")
        assertEquals(sprite, studio.workspace!!.session.selected!!.sprite)
    } }
}
