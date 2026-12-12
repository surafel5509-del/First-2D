package com.first2d.app

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.first2d.app.audio.GameAudio
import com.first2d.app.storage.AssetImporter
import com.first2d.app.storage.FileProjectStorage
import com.first2d.core.data.ProjectRepository
import com.first2d.core.model.AssetInfo
import com.first2d.editor.design.First2DTheme
import com.first2d.editor.state.BuildController
import com.first2d.editor.state.BuildOutput
import com.first2d.editor.state.EditorState
import com.first2d.editor.ui.AssetHost
import com.first2d.editor.ui.First2DApp
import com.first2d.renderer.art.BuiltinArt
import java.io.File

/**
 * The single Activity of the First2D editor.
 *
 * Responsibilities, all platform-specific so the modules stay testable:
 *  - lock the app to a fullscreen dark landscape window;
 *  - create app-private storage and the [ProjectRepository];
 *  - wire the image picker to the asset importer (Photo Picker on API 33+,
 *    `GetContent` fallback on older devices — no storage permission needed);
 *  - resolve asset files for the renderer's texture cache;
 *  - write game bundles to the app's external-files `exports` folder and share
 *    the latest one through the system share sheet.
 */
class MainActivity : ComponentActivity() {

    private lateinit var storage: FileProjectStorage
    private lateinit var repository: ProjectRepository
    private lateinit var editorState: EditorState
    private lateinit var importer: AssetImporter
    private lateinit var buildController: BuildController
    private lateinit var audio: GameAudio

    /** Import target: the project open when the picker was launched. */
    private var pendingImportProjectId: String? = null

    private val imagePicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(::importImage)
    }

    private val legacyPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let(::importImage)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        val storageRoot = File(filesDir, "first2d")
        storage = FileProjectStorage(storageRoot)
        repository = ProjectRepository(storage)
        importer = AssetImporter(this, storage)

        audio = GameAudio(this)

        val exportRoot = File(getExternalFilesDir(null) ?: File(storageRoot, "exports"), "exports")
        buildController = BuildController(
            output = object : BuildOutput {
                override fun save(fileName: String, bytes: ByteArray): String {
                    if (!exportRoot.exists() && !exportRoot.mkdirs()) {
                        throw IllegalStateException("Could not create the exports folder")
                    }
                    val file = File(exportRoot, fileName)
                    // Verify the write before reporting a path to the user.
                    file.writeBytes(bytes)
                    val readBack = file.length()
                    if (readBack != bytes.size.toLong()) {
                        throw IllegalStateException("Write verification failed: expected ${bytes.size} bytes, found $readBack")
                    }
                    return file.absolutePath
                }
            },
            openAsset = { source ->
                val projectId = editorState.project?.id ?: return@BuildController null
                runCatching { storage.readBytes("projects/$projectId/$source") }.getOrNull()
            },
        )

        editorState = EditorState(repository, audio = audio).apply {
            assetFileResolver = resolver@{ source ->
                val projectId = project?.id ?: return@resolver null
                storage.fileFor("projects/$projectId/$source").takeIf { it.isFile }
            }
            info("First2D ready — engine core loaded")
        }

        setContent {
            First2DTheme {
                First2DApp(
                    state = editorState,
                    buildController = buildController,
                    assets = object : AssetHost {
                        override fun pickImage() {
                            pendingImportProjectId = editorState.project?.id
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                imagePicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            } else {
                                legacyPicker.launch("image/*")
                            }
                        }

                        override fun thumbnail(asset: AssetInfo): Bitmap? = thumbnailFor(asset)
                    },
                    onShareArtifact = ::shareArtifact,
                )
            }
        }
    }

    /** Decodes a preview bitmap for the asset grid. */
    private fun thumbnailFor(asset: AssetInfo): Bitmap? {
        if (asset.isBuiltin) return BuiltinArt.bitmap(asset.source)
        val projectId = editorState.project?.id ?: return null
        val file = storage.fileFor("projects/$projectId/${asset.source}")
        return importer.thumbnail(file)
    }

    /**
     * Copies the picked image into the open project and registers it. Failures
     * are reported in the editor console instead of crashing or silently doing
     * nothing.
     */
    private fun importImage(uri: Uri) {
        val projectId = pendingImportProjectId ?: editorState.project?.id
        if (projectId == null) {
            editorState.error("Open a project before importing art")
            return
        }
        // Persist read access for the photo picker URI for this process.
        val project = runCatching { repository.loadProject(projectId) }.getOrElse {
            editorState.error("Could not open the project to import into: ${it.message}")
            return
        }
        val result = importer.importImage(uri, project)
        result.onSuccess { asset ->
            if (editorState.project?.id == projectId) {
                editorState.registerImportedAsset(asset)
            }
            editorState.success("Imported '${asset.name}' (${asset.width}×${asset.height})")
        }.onFailure {
            editorState.error("Import failed: ${it.message}")
        }
    }

    override fun onStop() {
        super.onStop()
        // Autosave on backgrounding: never lose the user's edits.
        if (::editorState.isInitialized) editorState.flushSave()
        if (::editorState.isInitialized) editorState.stopAudio()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::audio.isInitialized) audio.release()
    }

    /** The most recent exported bundle; opening it offers a system share sheet. */
    /** Offers the exported bundle through the system share sheet. */
    private fun shareArtifact(path: String) {
        val file = File(path)
        if (!file.isFile) {
            editorState.error("Export file is missing: $path")
            return
        }
        runCatching {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this,
                "$packageName.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, file.name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share game bundle"))
        }.onFailure {
            editorState.error("Could not share the bundle: ${it.message}")
        }
    }
}
