package io.first2d.android

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.android.AndroidApplication
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration
import io.first2d.editor.Host
import io.first2d.editor.Studio
import java.io.File

/**
 * Android host for the Studio. Documents arrive and leave through the Storage Access
 * Framework, so the editor never needs broad storage permissions. Only framework APIs are
 * used; the editor UI itself is drawn by First2D.
 */
class StudioActivity : AndroidApplication(), Host {
    private var textCallback: ((String) -> Unit)? = null
    private var fileCallback: ((String, File) -> Unit)? = null
    private var shareSource: File? = null
    private var studio: Studio? = null
    private val projectsDir: File by lazy { File(filesDir, "studio").apply { mkdirs() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val config = AndroidApplicationConfiguration().apply {
            useAccelerometer = false
            useCompass = false
            useGyroscope = false
            numSamples = 0
            depth = 0
        }
        studio = Studio(this)
        val view = initializeForView(studio, config)
        setContentView(view)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        view.setOnApplyWindowInsetsListener { v: View, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            }
            insets
        }
    }

    override val projects: File get() = projectsDir

    override fun prompt(title: String, current: String, multiline: Boolean, submit: (String) -> Unit) {
        runOnUiThread {
            textCallback = submit
            val input = EditText(this).apply {
                setText(current)
                setSingleLine(!multiline)
                if (multiline) {
                    minLines = 8
                    setHorizontallyScrolling(false)
                }
            }
            val frame = FrameLayout(this).apply {
                setPadding(40, 18, 40, 0)
                addView(input)
            }
            AlertDialog.Builder(this)
                .setTitle(title)
                .setView(frame)
                .setPositiveButton("OK") { _, _ ->
                    val callback = textCallback
                    textCallback = null
                    val value = if (multiline) input.text.toString() else input.text.toString().trim()
                    Gdx.app.postRunnable { callback?.invoke(value) }
                }
                .setNegativeButton("Cancel") { _, _ -> textCallback = null }
                .show()
        }
    }

    override fun pick(submit: (name: String, file: File) -> Unit) {
        fileCallback = submit
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }, PICK)
    }

    override fun share(file: File, name: String) {
        shareSource = file
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_TITLE, name)
        }, SHARE)
    }

    override fun stage(submit: (directory: File) -> Unit) {
        // Staging needs a writable tree that a companion build host can read. The cache copy is
        // shared as a single archive through ACTION_CREATE_DOCUMENT when requested.
        val target = File(cacheDir, "export").apply { deleteRecursively(); mkdirs() }
        Gdx.app.postRunnable { submit(target) }
    }

    @Deprecated("Storage Access Framework results")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode != Activity.RESULT_OK) return
        when (requestCode) {
            PICK -> {
                val callback = fileCallback ?: return
                fileCallback = null
                val name = (displayName(uri) ?: "asset").replace(Regex("[^A-Za-z0-9._ -]"), "_")
                val copy = File(File(cacheDir, "imports").apply { mkdirs() }, name)
                Gdx.app.postRunnable {
                    try {
                        contentResolver.openInputStream(uri)?.use { input ->
                            val out = copy.outputStream()
                            val written = out.use { stream ->
                                val buffer = ByteArray(64 * 1024)
                                var total = 0L
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    total += read
                                    require(total <= 32L * 1024 * 1024) { "Asset exceeds 32 MiB" }
                                    stream.write(buffer, 0, read)
                                }
                                total
                            }
                            require(written > 0) { "Empty file" }
                        } ?: error("Unable to read the selected document")
                        callback(name, copy)
                    } catch (ex: Exception) {
                        Gdx.app.error("First2D", "Import failed: ${ex.message}")
                    }
                }
            }
            SHARE -> {
                val source = shareSource ?: return
                shareSource = null
                Gdx.app.postRunnable {
                    try {
                        contentResolver.openOutputStream(uri)?.use { out ->
                            source.inputStream().use { it.copyTo(out) }
                        } ?: error("Unable to open the destination")
                        Gdx.app.log("First2D", "Saved ${source.name}")
                    } catch (ex: Exception) {
                        Gdx.app.error("First2D", "Save failed: ${ex.message}")
                    }
                }
            }
        }
    }

    private fun displayName(uri: Uri): String? =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    override fun onPause() {
        super.onPause()
        studio?.pause()
    }

    override fun onResume() {
        super.onResume()
        studio?.resume()
    }

    companion object {
        const val PICK = 71
        const val SHARE = 72
    }
}
