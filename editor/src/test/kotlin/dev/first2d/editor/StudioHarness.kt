package dev.first2d.editor

import dev.first2d.projects.*
import java.io.Closeable
import java.nio.file.Files

internal class StudioHarness(val width: Int = 800, val height: Int = 360, seed: (ProjectStore) -> Unit = {}) : StudioHost, Closeable {
    private val folder = Files.createTempDirectory("first2d-editor").toFile()
    private val prefs = mutableMapOf<String, Int>()
    val surface = Raster(width, height, folder)
    val store = ProjectStore(folder.resolve("projects"))
    var response = ""
    var failWrites = false
    /** Runs against the empty library before the studio first reads it. */
    val studio: Studio
    init {
        seed(store)
        studio = Studio(this, store)
    }
    override fun redraw(delayMillis: Long) = Unit
    override fun <T> disk(task: () -> T, complete: (Result<T>) -> Unit) = complete(runCatching {
        check(!failWrites) { "Not enough space" }
        task()
    })
    override fun input(title: String, initial: String, numeric: Boolean, accept: (String) -> Unit) = accept(response)
    override fun editCode(title: String, initial: String, accept: (String) -> Unit) = accept(response)
    val output = TestAudio()
    override val audio = dev.first2d.engine.audio.AudioMixer(output)
    override fun pickSound(complete: (Result<ImportedSound>?) -> Unit) {
        complete(Result.success(ImportedSound(SoundAsset("Track"), byteArrayOf(1, 2, 3))))
    }
    override fun pickImage(complete: (Result<ImportedImage>?) -> Unit) {
        val image = surface.assets.resolve("sprites/pilot.png").readBytes()
        complete(Result.success(ImportedImage(ImageAsset("Local image", 24, 24), image)))
    }
    var backup: ByteArray? = null
    override fun saveBackup(name: String, write: (java.io.OutputStream) -> Unit, complete: (Result<String>?) -> Unit) {
        complete(runCatching {
            val bytes = java.io.ByteArrayOutputStream()
            write(bytes); backup = bytes.toByteArray(); name
        })
    }
    override fun openBackup(read: (java.io.InputStream) -> Project, complete: (Result<Project>?) -> Unit) {
        complete(backup?.let { runCatching { read(it.inputStream()) } })
    }
    var buildRequest: Project? = null
    override fun buildApk(project: Project, progress: (dev.first2d.export.BuildStep) -> Unit, complete: (Result<String>?) -> Unit) {
        buildRequest = project
        complete(Result.failure(IllegalStateException("Destination unavailable")))
    }
    override fun preference(key: String, fallback: Int) = prefs.getOrDefault(key, fallback)
    override fun setPreference(key: String, value: Int) { prefs[key] = value }
    val texts = mutableMapOf<String, String>()
    override fun text(key: String): String? = texts[key]
    override fun setText(key: String, value: String?) { if (value == null) texts.remove(key) else texts[key] = value }
    override fun close() { folder.deleteRecursively() }
    fun draw() = studio.render(surface, width.toFloat(), height.toFloat())
    fun action(label: String) = studio.actions.firstOrNull { it.label == label }?.bounds
        ?: error("Missing target: $label. Found ${studio.actions.map { it.label }}")
    fun tap(label: String) {
        val area = action(label)
        check(area.cx in 0f..width.toFloat() && area.cy in 0f..height.toFloat()) { "Not in viewport: $label" }
        studio.down(1, area.cx, area.cy)
        studio.up(1, area.cx, area.cy)
        draw()
    }
}
