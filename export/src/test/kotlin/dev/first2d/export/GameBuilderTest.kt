package dev.first2d.export

import dev.first2d.projects.*
import dev.first2d.engine.audio.Cue
import dev.first2d.engine.sprite.Sprite
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.zip.ZipFile
import kotlin.test.*

class GameBuilderTest {
    private val tmp = Files.createTempDirectory("first2d-pack").toFile()
    private val project = Template.FOREST.create("Sample").copy(
        config = GameConfig("Forest Quest", "dev.first2d.forestquest", Orientation.LANDSCAPE, "pilot"))
    private val assets = File(System.getProperty("assets"))
    private fun open(key: String): InputStream = (if (key == "player.bin") File(System.getProperty("player"))
        else assets.resolve(key)).inputStream()
    @AfterTest fun cleanUp() { tmp.deleteRecursively() }

    @Test fun buildsSignedStandaloneGameFromRealPlayer() {
        val identity = ephemeralKey()
        val events = mutableListOf<BuildStep>()
        val output = GameBuilder(::open).build(project, identity, tmp, events::add)
        assertEquals(listOf(BuildStep.PREPARING, BuildStep.PACKAGING, BuildStep.SIGNING, BuildStep.VERIFYING), events)
        ZipFile(output).use { zip ->
            fun bytes(path: String) = zip.getInputStream(zip.getEntry(path)).use { it.readBytes() }
            val manifest = bytes("AndroidManifest.xml").toString(Charsets.UTF_16LE)
            assertTrue(manifest.contains("Forest Quest"))
            assertTrue(manifest.contains("dev.first2d.forestquest"))
            assertFalse(manifest.contains("dev.first2d.generated"))
            assertTrue(bytes("resources.arsc").toString(Charsets.UTF_16LE).contains("dev.first2d.forestquest"))
            assertEquals(project, ProjectJson.decode(bytes("assets/game.json").decodeToString()))
            val icon = zip.entries().asSequence().single {
                it.name.startsWith("res/") && it.name.substringAfterLast('.').lowercase() in setOf("png", "webp")
            }
            assertContentEquals(assets.resolve("sprites/pilot.png").readBytes(), bytes(icon.name))
            assertNotNull(zip.getEntry("classes.dex")); assertNotNull(zip.getEntry("assets/sprites/grass.png"))
            assertNotNull(zip.getEntry("assets/sprites/pilot_frames.png"))
            assertNotNull(zip.getEntry("assets/art/grove.jpg")); assertNull(zip.getEntry("assets/art/neon.jpg"))
            assertNull(zip.getEntry("assets/player.bin"))
        }
        System.getProperty("sampleApk")?.let { output.copyTo(File(it), overwrite = true) }
        output.delete()
        // Missing assets must not produce an APK or a successful verification event.
        val broken = GameBuilder { if (it.endsWith("gem.png")) error("Missing image") else open(it) }
        events.clear()
        assertFailsWith<IllegalStateException> { broken.build(project, identity, tmp, events::add) }
        assertFalse(BuildStep.VERIFYING in events)
        assertFalse(tmp.listFiles()!!.any { it.extension == "apk" })
    }

    @Test fun projectAssetsAndUnicodeLabelsSurvivePackaging() {
        val art = ImageAsset("Imported", 24, 24)
        val track = SoundAsset("Music", Cue.MUSIC)
        val source = project.scene.objects.last().copy(sprite = Sprite(art.id))
        val custom = project.copy(config = GameConfig("ጨዋታ Demo", "com.studio.demo", Orientation.PORTRAIT, art.id),
            scenes = listOf(project.scene.copy(objects = listOf(source))), images = listOf(art), sounds = listOf(track))
        val audio = track.path(custom.id)
        val image = checkNotNull(custom.spritePath(art.id))
        val audioBytes = ByteArray(1024) { (it and 127).toByte() }
        val builder = GameBuilder { key -> when (key) {
            audio -> audioBytes.inputStream()
            image -> open("sprites/pilot.png")
            else -> open(key)
        } }
        val apk = builder.build(custom, ephemeralKey(), tmp) {}
        ZipFile(apk).use { zip ->
            val entry = zip.getEntry("assets/$audio")
            assertEquals(java.util.zip.ZipEntry.STORED, entry.method)
            assertContentEquals(audioBytes, zip.getInputStream(entry).use { it.readBytes() })
            assertNotNull(zip.getEntry("assets/$image"))
            val manifest = zip.getInputStream(zip.getEntry("AndroidManifest.xml")).use { it.readBytes() }
            assertTrue(manifest.toString(Charsets.UTF_16LE).contains("ጨዋታ Demo"))
        }
    }

    @Test fun tankCommandExportsItsBundledSpritesLuaAndWorldMode() {
        val tank = Template.TANK.create("Tank package").copy(
            config = GameConfig("Tank Command", "com.studio.tankcommand", Orientation.LANDSCAPE))
        val identity = ephemeralKey()
        val apk = GameBuilder(::open).build(tank, identity, tmp) {}
        ZipFile(apk).use { zip ->
            for (asset in listOf("tank_blue", "tank_red", "tank_shell", "tank_base"))
                assertNotNull(zip.getEntry("assets/sprites/$asset.png"), "$asset is bundled")
            val encoded = zip.getInputStream(zip.getEntry("assets/game.json")).use { it.readBytes().decodeToString() }
            val restored = ProjectJson.decode(encoded)
            assertTrue(restored.scene.world.tankShooter)
            assertEquals(4, restored.scene.objects.count { it.role == dev.first2d.engine.scene.Role.HAZARD })
        }
        apk.delete()
    }

    @Test fun validationBeforeBuilding() {
        for (bad in listOf("", "no_dot", "1.game", "my..game", "dev.first2d.app", "game.foo-bar")) {
            assertFails { validateGame(project.copy(config = GameConfig("Game", bad))) }
        }
        assertFails { validateGame(Template.BLANK.create("Blank").copy(config = project.config)) }
        // The runtime refuses to start such a scene, so the build refuses it first.
        val scene = project.scene
        val platform = scene.objects.first { it.role == dev.first2d.engine.scene.Role.SOLID }
        val attached = scene.copy(objects = scene.objects.map {
            if (it.role == dev.first2d.engine.scene.Role.PLAYER) it.copy(parentId = platform.id) else it
        })
        val error = assertFailsWith<IllegalArgumentException> { validateGame(project.copy(scenes = listOf(attached))) }
        assertEquals("Level 1: the Player must be a root object. Detach it from its parent.", error.message)
        assertFails { PlayerResources.manifest(ByteArray(64), project.config!!) }
        assertFails { PlayerResources.table(ByteArray(64), "com.game") }
    }

    /** Throwaway identity, local to this test. Android uses the device keystore instead. */
    private fun ephemeralKey(): SigningIdentity {
        val file = tmp.resolve("test.p12")
        val password = UUID.randomUUID().toString()
        val tool = if (File.separatorChar == '\\') "keytool.exe" else "keytool"
        val result = ProcessBuilder(File(System.getProperty("java.home"), "bin/$tool").absolutePath,
            "-genkeypair", "-keyalg", "RSA", "-storetype", "PKCS12", "-keystore", file.path,
            "-alias", "test", "-storepass", password, "-dname", "CN=Local Test").inheritIO().start().waitFor()
        assertEquals(0, result)
        val store = KeyStore.getInstance("PKCS12")
        file.inputStream().use { store.load(it, password.toCharArray()) }
        return SigningIdentity(store.getKey("test", password.toCharArray()) as PrivateKey,
            store.getCertificate("test") as X509Certificate)
    }
}
