package dev.first2d.editor

import dev.first2d.export.BuildStep
import dev.first2d.projects.ImportedImage
import dev.first2d.projects.Project
import java.io.InputStream
import java.io.OutputStream

/** The platform owns the event loop and native keyboard. Callbacks always return on the UI thread. */
interface StudioHost {
    val audio: dev.first2d.engine.audio.AudioMixer
    fun pickSound(complete: (Result<dev.first2d.projects.ImportedSound>?) -> Unit)
    fun redraw(delayMillis: Long = 0)
    fun <T> disk(task: () -> T, complete: (Result<T>) -> Unit)
    fun input(title: String, initial: String, numeric: Boolean = false, accept: (String) -> Unit)
    fun editCode(title: String, initial: String, accept: (String) -> Unit)
    fun pickImage(complete: (Result<ImportedImage>?) -> Unit)
    /** Hosts run the provided read/write operations on the same serial queue as disk(). */
    fun saveBackup(name: String, write: (OutputStream) -> Unit, complete: (Result<String>?) -> Unit)
    fun openBackup(read: (InputStream) -> Project, complete: (Result<Project>?) -> Unit)
    fun buildApk(project: Project, progress: (BuildStep) -> Unit, complete: (Result<String>?) -> Unit)
    fun preference(key: String, fallback: Int): Int
    fun setPreference(key: String, value: Int)
    /** Stored text, or null when [key] holds nothing. */
    fun text(key: String): String?
    /** Keeps [value] under [key]; null removes it. */
    fun setText(key: String, value: String?)
}

internal class Preferences(private val host: StudioHost) {
    var grid = host.preference("grid", 1) == 1
        set(value) { field = value; host.setPreference("grid", if (value) 1 else 0) }
    var snap = host.preference("snap", 0) == 1
        set(value) { field = value; host.setPreference("snap", if (value) 1 else 0) }
    var spacing = host.preference("spacing", 32).takeIf { it in listOf(8, 16, 32, 64) } ?: 32
        set(value) { field = value; host.setPreference("spacing", value) }
}
