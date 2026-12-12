package dev.first2d.projects

import dev.first2d.engine.audio.Cue
import dev.first2d.engine.tile.*
import java.io.*
import java.nio.file.Files
import java.util.zip.*
import kotlin.test.*

class ProjectArchiveTest {
    private val tmp = Files.createTempDirectory("first2d-archive").toFile()
    private val store = ProjectStore(tmp)
    private val sound = SoundAsset("Theme", Cue.MUSIC)
    private val original = Template.CITY.create("Grove").copy(sounds = listOf(sound))
    @AfterTest fun cleanup() { tmp.deleteRecursively() }

    @Test fun restoresEditableIndependentCopyWithAssetsTilesAndConfig() {
        val map = TileMap().paint(mapOf(Cell(1, 4) to Tile("sod", Collision.LEDGE)))
        val source = original.replace(original.scene.copy(tiles = map)).copy(config = GameConfig("Demo", "studio.game"))
        val bytes = byteArrayOf(1, 2, 3, 4, 5)
        store.save(source); store.saveSound(source.id, ImportedSound(sound, bytes))
        val buffer = ByteArrayOutputStream()
        store.archive.write(source, buffer)
        val copy = store.archive.restore(buffer.toByteArray().inputStream(), listOf(source))
        assertNotEquals(copy.id, source.id); assertEquals("Grove 2", copy.name)
        assertEquals(source.copy(id = copy.id, name = copy.name, modified = copy.modified), copy)
        store.delete(source)
        assertContentEquals(bytes, store.soundFile(copy.id, sound).readBytes())
        assertEquals(copy, store.load().projects.single())
    }
    @Test fun incompleteOrUnrecognizedArchivesNeverCreatePartialProjects() {
        store.save(original)
        for (name in listOf(null, "unlisted.txt")) {
            val buf = ByteArrayOutputStream()
            ZipOutputStream(buf).use { zip ->
                zip.putNextEntry(ZipEntry("project.json")); zip.write(ProjectJson.encode(original).toByteArray()); zip.closeEntry()
                if (name != null) { zip.putNextEntry(ZipEntry(name)); zip.write(0); zip.closeEntry() }
            }
            assertFails { store.archive.restore(buf.toByteArray().inputStream(), listOf(original)) }
            assertEquals(listOf(original.id), tmp.list()!!.toList())
        }
        assertFails { store.archive.restore(byteArrayOf(0, 1).inputStream(), emptyList()) }
        assertEquals(original, store.load().projects.single())
    }
}
