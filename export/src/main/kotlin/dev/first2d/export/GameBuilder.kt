package dev.first2d.export

import com.android.apksig.ApkSigner
import com.android.apksig.ApkVerifier
import dev.first2d.engine.audio.Cue
import dev.first2d.engine.render.Weight
import dev.first2d.engine.scene.Role
import dev.first2d.engine.script.signalError
import dev.first2d.engine.script.LuaScriptRuntime
import dev.first2d.projects.*
import java.io.File
import java.io.InputStream
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class BuildStep(val title: String) {
    PREPARING("Checking scenes…"), PACKAGING("Packaging game…"), SIGNING("Signing APK…"),
    VERIFYING("Verifying APK…"), SAVING("Saving APK…")
}

class SigningIdentity(val key: PrivateKey, val certificate: X509Certificate)

fun validateGame(project: Project): GameConfig {
    val config = requireNotNull(project.config) { "Set an app name and package ID." }
    require(config.title.isNotBlank() && config.title.length <= NAME_LIMIT && !config.title.any(Char::isISOControl)) {
        "Enter an app name of 1–$NAME_LIMIT characters."
    }
    val id = config.packageId
    require(id.length <= 100 && id.matches(Regex("[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+")) &&
            id != "dev.first2d.app" && !id.startsWith("android.")) { "Use a unique package ID like com.studio.mygame." }
    require(config.icon == null || project.spritePath(checkNotNull(config.icon)) != null) { "Choose an available icon." }
    for (scene in project.scenes) {
        val player = scene.objects.singleOrNull { it.visible && it.role == Role.PLAYER }
        require(player != null) { "${scene.name}: add one visible Player." }
        require(player.parentId == null) { "${scene.name}: the Player must be a root object. Detach it from its parent." }
        require(player.transform.width <= scene.world.bounds.w && player.transform.height <= scene.world.bounds.h) { "${scene.name}: Player is too large." }
        scene.signalError(project.scenes)?.let { throw IllegalArgumentException("${scene.name}: $it") }
        try { LuaScriptRuntime.validate(scene.luaScript) }
        catch (error: Throwable) { throw IllegalArgumentException("${scene.name}: Lua script: ${error.message ?: "invalid script"}") }
        require(scene.tiles.keys.all { project.spritePath(it) != null }) { "${scene.name}: missing tile." }
        require(scene.objects.all { project.spritePath(it.sprite.key) != null }) { "${scene.name}: missing sprite." }
    }
    return config
}

/** Builds entirely offline from the Gradle-built player, never from an external APK or user-supplied code. */
class GameBuilder(private val open: (String) -> InputStream) {
    fun build(project: Project, identity: SigningIdentity, cache: File, progress: (BuildStep) -> Unit): File {
        progress(BuildStep.PREPARING)
        val config = validateGame(project)
        val input = File.createTempFile("unsigned-", ".apk", cache)
        val output = File.createTempFile("game-", ".apk", cache)
        try {
            progress(BuildStep.PACKAGING)
            pack(project, config, input)
            progress(BuildStep.SIGNING)
            val signer = ApkSigner.SignerConfig.Builder("First2D", identity.key, listOf(identity.certificate)).build()
            ApkSigner.Builder(listOf(signer)).setInputApk(input).setOutputApk(output)
                .setMinSdkVersion(26).setV1SigningEnabled(false).setV2SigningEnabled(true)
                .setV3SigningEnabled(false).setV4SigningEnabled(false).build().sign()
            progress(BuildStep.VERIFYING)
            val result = ApkVerifier.Builder(output).setMinCheckedPlatformVersion(26).build().verify()
            check(result.isVerified && result.isVerifiedUsingV2Scheme && identity.certificate in result.signerCertificates) {
                "APK verification failed: ${result.errors.firstOrNull() ?: "unexpected certificate"}"
            }
            return output
        } catch (error: Throwable) {
            output.delete()
            throw error
        } finally { input.delete() }
    }

    private fun pack(project: Project, config: GameConfig, target: File) {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(open("player.bin").buffered()).use { player ->
            while (true) {
                val entry = player.nextEntry ?: break
                if (entry.name == "resources.arsc" || entry.name == "AndroidManifest.xml" ||
                    entry.name.matches(Regex("classes[0-9]*\\.dex")) || entry.name.startsWith("res/")) {
                    entries[entry.name] = player.readBytes()
                }
            }
        }
        check(entries.containsKey("classes.dex")) { "Standalone player is missing." }
        PlayerResources.manifest(entries.getValue("AndroidManifest.xml"), config)
        val table = checkNotNull(entries.remove("resources.arsc"))
        PlayerResources.table(table, config.packageId)
        // AGP may rename resource paths (e.g. res/E1.png), while the compiled resource table
        // retains the mapping from drawable/game_icon to that path. The standalone template has
        // exactly one raster drawable: its app icon. Keep this lookup independent of AGP's names.
        val icon = entries.keys.single { it.startsWith("res/") && it.substringAfterLast('.').lowercase() in setOf("png", "webp") }
        entries[icon] = open(config.icon?.let(project::spritePath) ?: "logo.png").use { it.readBytes() }
        ZipOutputStream(target.outputStream().buffered()).use { zip ->
            // Android 11+ requires uncompressed, 4-byte-aligned resources.arsc. First entry: 30 + 14 bytes.
            zip.putNextEntry(ZipEntry("resources.arsc").apply {
                method = ZipEntry.STORED
                size = table.size.toLong(); compressedSize = size
                crc = CRC32().apply { update(table) }.value
            })
            zip.write(table); zip.closeEntry()
            for ((name, data) in entries) zip.bytes(name, data)
            // Instances are already materialized. Do not ship unused prototypes or editor-only links.
            val game = if (project.prefabs.isEmpty()) project else project.copy(prefabs = emptyList(),
                scenes = project.scenes.map { scene -> scene.copy(objects = scene.objects.map { it.copy(prefabId = null) }) })
            zip.bytes("assets/game.json", ProjectJson.encode(game).toByteArray())
            // Stored entries let MediaPlayer use AssetFileDescriptor without copying music on launch.
            for (sound in project.sounds.filter { it.cue != Cue.NONE }.distinctBy { it.path(project.id) }) {
                val path = sound.path(project.id)
                val crc32 = CRC32()
                val buffer = ByteArray(65536)
                var length = 0L
                open(path).use { input ->
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        length += count
                        crc32.update(buffer, 0, count)
                    }
                }
                zip.putNextEntry(ZipEntry("assets/$path").apply {
                    method = ZipEntry.STORED; size = length; compressedSize = size; crc = crc32.value
                })
                open(path).use { it.copyTo(zip) }
                zip.closeEntry()
            }
            for (key in gameAssets(project)) {
                zip.putNextEntry(ZipEntry("assets/$key"))
                open(key).use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    private fun ZipOutputStream.bytes(name: String, bytes: ByteArray) {
        putNextEntry(ZipEntry(name)); write(bytes); closeEntry()
    }

    private fun gameAssets(project: Project) = buildSet {
        add("fonts/OFL.txt"); add("icons/LICENSE.txt"); add("sprites/gem.png")
        add("licenses/Apache-2.0.txt"); add("licenses/NOTICE.txt")
        Weight.entries.forEach { add("fonts/Inter-${it.value}.ttf") }
        for (icon in listOf("arrow-left", "arrow-right", "arrow-up", "arrow-down", "rotate-cw", "pause", "play", "x")) {
            add("icons/$icon.png")
        }
        for (scene in project.scenes) {
            scene.backdrop.image?.let { add(it) }
            scene.tiles.keys.forEach { add(checkNotNull(project.spritePath(it))) }
            scene.objects.forEach { add(checkNotNull(project.spritePath(it.sprite.key))) }
            if (scene.world.tankShooter) add(checkNotNull(project.spritePath("tank_shell")))
        }
    }
}
