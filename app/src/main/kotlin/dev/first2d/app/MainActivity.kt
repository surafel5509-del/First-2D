package dev.first2d.app

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import dev.first2d.editor.Studio
import dev.first2d.editor.StudioHost
import dev.first2d.export.BuildStep
import dev.first2d.platform.CanvasActivity
import dev.first2d.projects.ImportedImage
import dev.first2d.projects.ImportedSound
import dev.first2d.projects.NAME_LIMIT
import dev.first2d.projects.Project
import dev.first2d.projects.ProjectStore
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Executors

class MainActivity : CanvasActivity(), StudioHost {
    private val main = Handler(Looper.getMainLooper())
    private val preferences by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private lateinit var studio: Studio

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        studio = Studio(this, ProjectStore(filesDir.resolve("projects")), state?.getString("project"))
        show(studio)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("project", studio.projectId)
        super.onSaveInstanceState(outState)
    }

    override fun preference(key: String, fallback: Int) = preferences.getInt(key, fallback)
    override fun setPreference(key: String, value: Int) { preferences.edit().putInt(key, value).apply() }
    override fun text(key: String): String? = preferences.getString(key, null)
    override fun setText(key: String, value: String?) {
        preferences.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
    }

    override fun <T> disk(task: () -> T, complete: (Result<T>) -> Unit) {
        diskWorker.execute {
            val result = runCatching(task)
            main.post { if (!isDestroyed && !isFinishing) complete(result) }
        }
    }

    override fun input(title: String, initial: String, numeric: Boolean, accept: (String) -> Unit) {
        val padding = (24 * resources.displayMetrics.density).toInt()
        val field = EditText(this).apply {
            inputType = when {
                numeric -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
                title == "Package ID" -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            }
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            filters = arrayOf(InputFilter.LengthFilter(if (title == "Package ID") 100 else NAME_LIMIT))
            setSingleLine()
            setText(initial)
            selectAll()
        }
        val content = android.widget.FrameLayout(this).apply { setPadding(padding, 0, padding, 0); addView(field) }
        val dialog = AlertDialog.Builder(this).setTitle(title).setView(content)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ -> accept(field.text.toString()); redraw() }.create()
        field.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_DONE) false
            else { dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); true }
        }
        field.requestFocus()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.show()
    }

    override fun editCode(title: String, initial: String, accept: (String) -> Unit) {
        val padding = (20 * resources.displayMetrics.density).toInt()
        val editor = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
            typeface = android.graphics.Typeface.MONOSPACE
            gravity = Gravity.TOP or Gravity.START
            minLines = 14; maxLines = 26
            filters = arrayOf(InputFilter.LengthFilter(65_536))
            setText(initial)
            setSelection(text.length)
            setPadding(padding, padding, padding, padding)
        }
        val scroll = android.widget.ScrollView(this).apply { addView(editor) }
        AlertDialog.Builder(this).setTitle(title).setView(scroll)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("Save script") { _, _ -> accept(editor.text.toString()); redraw() }
            .show()
        editor.requestFocus()
    }

    private var backupResult: ((android.net.Uri?) -> Unit)? = null

    @Suppress("DEPRECATION")
    private fun pickBackup(intent: Intent, fail: (Throwable) -> Unit) {
        intent.addCategory(Intent.CATEGORY_OPENABLE)
        try { startActivityForResult(intent, PROJECT_DOCUMENT) }
        catch (error: Exception) { backupResult = null; fail(error) }
    }

    override fun saveBackup(name: String, write: (OutputStream) -> Unit, complete: (Result<String>?) -> Unit) {
        backupResult = { uri ->
            if (uri == null) complete(null) else disk({
                val tmp = File.createTempFile("project-", ".zip", cacheDir)
                try {
                    tmp.outputStream().use(write)
                    copyVerified(tmp, uri)
                } finally { tmp.delete() }
            }, complete)
        }
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, name)
        }
        pickBackup(intent) { complete(Result.failure(it)) }
    }

    override fun openBackup(read: (InputStream) -> Project, complete: (Result<Project>?) -> Unit) {
        backupResult = { uri ->
            if (uri == null) complete(null) else disk({
                val source = contentResolver.openInputStream(uri) ?: error("Cannot open the selected document.")
                source.use(read)
            }, complete)
        }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type = "*/*" }
        pickBackup(intent) { complete(Result.failure(it)) }
    }

    private var pendingGame: File? = null
    private var savedResult: ((Result<String>?) -> Unit)? = null

    @Suppress("DEPRECATION")
    override fun buildApk(project: Project, progress: (BuildStep) -> Unit, complete: (Result<String>?) -> Unit) {
        diskWorker.execute {
            val result = runCatching { buildGame(project) { step -> main.post { if (!isDestroyed) progress(step) } } }
            main.post {
                if (isDestroyed || isFinishing) result.getOrNull()?.delete()
                else result.fold({ apk ->
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/vnd.android.package-archive"
                        putExtra(Intent.EXTRA_TITLE, "${project.config!!.packageId}.apk")
                    }
                    pendingGame = apk
                    savedResult = complete
                    progress(BuildStep.SAVING)
                    try { startActivityForResult(intent, SAVE_GAME) }
                    catch (error: Exception) {
                        apk.delete(); pendingGame = null; savedResult = null
                        complete(Result.failure(error))
                    }
                }, { complete(Result.failure(it)) })
            }
        }
    }

    private fun finishExport(destination: android.net.Uri?) {
        val file = pendingGame ?: return
        val complete = savedResult ?: return
        pendingGame = null; savedResult = null
        if (destination == null) { file.delete(); complete(null) }
        else disk({ try { copyVerified(file, destination) } finally { file.delete() } }, complete)
    }

    override fun onDestroy() {
        pendingGame?.delete()
        super.onDestroy()
    }

    private var soundResult: ((Result<ImportedSound>?) -> Unit)? = null

    @Suppress("DEPRECATION")
    override fun pickSound(complete: (Result<ImportedSound>?) -> Unit) {
        soundResult = complete
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
        }
        try { startActivityForResult(intent, PICK_SOUND) }
        catch (error: Exception) { soundResult = null; complete(Result.failure(error)) }
    }

    private var imageResult: ((Result<ImportedImage>?) -> Unit)? = null

    @Suppress("DEPRECATION")
    override fun pickImage(complete: (Result<ImportedImage>?) -> Unit) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/png", "image/jpeg", "image/webp"))
        }
        imageResult = complete
        try { startActivityForResult(intent, PICK_IMAGE) }
        catch (error: Exception) { imageResult = null; complete(Result.failure(error)) }
    }

    @Deprecated("Platform document picker callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == PROJECT_DOCUMENT) {
            val handle = backupResult
            backupResult = null
            handle?.invoke(if (resultCode == RESULT_OK) data?.data else null)
            return
        }
        if (requestCode == SAVE_GAME) return finishExport(if (resultCode == RESULT_OK) data?.data else null)
        if (requestCode == PICK_SOUND) {
            val complete = soundResult ?: return
            soundResult = null
            val uri = data?.data
            if (resultCode != RESULT_OK || uri == null) complete(null)
            else disk({ importSound(uri) }, complete)
            return
        }
        if (requestCode != PICK_IMAGE) return
        val complete = imageResult ?: return
        imageResult = null
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) complete(null)
        else disk({ contentResolver.importImage(uri) }, complete)
    }

    private companion object {
        const val PICK_IMAGE = 4
        const val SAVE_GAME = 5
        const val PICK_SOUND = 6
        const val PROJECT_DOCUMENT = 7
        // One queue across activity recreation. A load can never overtake an earlier autosave.
        val diskWorker = Executors.newSingleThreadExecutor()
    }
}
