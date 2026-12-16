package dev.first2d.projects

import dev.first2d.engine.scene.Scene
import java.nio.file.Files
import kotlin.test.*

class ProjectStoreTest {
    private val tmp = Files.createTempDirectory("first2d").toFile()
    private val root = tmp.resolve("projects")
    private val store = ProjectStore(root)
    @AfterTest fun cleanUp() { tmp.deleteRecursively() }

    @Test fun deletingAllProjectsDoesNotReinstallExamples() {
        val samples = store.load().projects
        assertEquals(listOf("Forest Quest", "Neon Dash", "Sky Islands", "Lantern Grove"), samples.map { it.name })
        samples.forEach(store::delete)
        assertTrue(ProjectStore(root).load().projects.isEmpty())
    }

    @Test fun reopenRenameDuplicateAndDelete() {
        val original = Template.CITY.create("2D — ጨዋታ")
        val image = ImageAsset("player.png", 16, 32)
        val scene = original.scene
        val renamed = original.copy(name = "Runs / jumps", scenes = listOf(Scene(), scene), images = listOf(image))
        store.save(original)
        val source = store.imageFile(original.id, image.id)
        source.parentFile.mkdirs()
        source.writeText("image data")
        store.save(renamed)
        assertEquals(renamed, ProjectStore(root).load().projects.single())
        val copy = store.duplicate(renamed, "Copy")
        assertNotEquals(original.id, copy.id)
        assertEquals(renamed.scene, copy.scene)
        store.delete(renamed)
        assertFalse(source.exists())
        assertEquals("image data", store.imageFile(copy.id, image.id).readText())
        assertEquals(copy, ProjectStore(root).load().projects.single())
    }

    @Test fun preservesDamagedOrFutureFilesAndShowsOthers() {
        val initial = store.load().projects
        val bad = root.resolve("${initial[0].id}/project.json")
        val future = root.resolve("${initial[1].id}/project.json")
        bad.writeText("{")
        future.writeText("{\"format\":99}")
        val library = store.load()
        assertEquals(2, library.failures.size)
        assertEquals(initial.drop(2), library.projects)
        assertEquals("{\"format\":99}", future.readText())
        assertEquals("{", bad.readText())
    }

    @Test fun legacyForestQuestUpgradesWithoutLosingControlsAnimationOrBuildSettings() {
        // Real format-1 document from the v0.1 standalone game, not a mock of the current writer.
        val source = checkNotNull(javaClass.getResource("/forest-v1.json")).readText()
        val legacy = ProjectJson.decode(source)
        val doc = root.resolve("${legacy.id}/project.json")
        doc.parentFile.mkdirs(); doc.writeText(source)
        val project = store.load().projects.single()
        assertEquals(source, doc.readText()) // Reading alone never rewrites an older document.
        assertEquals(legacy, project)
        assertEquals(dev.first2d.engine.scene.World(), project.scene.world)
        assertTrue(project.scene.signals.isEmpty()); assertEquals(0, project.scene.tiles.count)
        assertEquals(dev.first2d.engine.script.platformer, project.scene.script)
        assertEquals(pilot, project.scene.objects.last().sprite)
        assertEquals("dev.first2d.forestquest", project.config?.packageId)
        val edited = project.copy(name = "Forest v2")
        store.save(edited)
        assertEquals(3, org.json.JSONObject(doc.readText()).getInt("format"))
        assertEquals(edited, store.load().projects.single())
    }

    @Test fun failedCopyLeavesNoPartialProject() {
        val source = Template.BLANK.create("Untitled").copy(images = listOf(ImageAsset("missing", 8, 8)))
        store.save(source)
        assertFails { store.duplicate(source, "Copy") }
        assertEquals(listOf(source), store.load().projects)
        assertEquals(emptyList(), store.load().failures)
    }

    @Test fun namesAreNotPaths() {
        val existing = store.load().projects
        assertFails { store.imageFile("..", "..") }
        assertFails { projectName("   ", existing) }
        assertFails { projectName("NEON dash", existing) }
        assertEquals("Neon Dash 2", suggestName("Neon Dash", existing))
        assertEquals("Hello", projectName(" Hello ", existing))
    }
}
