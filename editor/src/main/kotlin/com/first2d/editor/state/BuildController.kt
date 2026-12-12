package com.first2d.editor.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.first2d.core.export.BuildIssue
import com.first2d.core.export.ExportException
import com.first2d.core.export.GameBundle
import com.first2d.core.export.GameExporter
import com.first2d.core.export.PreparedExport
import com.first2d.editor.design.ConsoleLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** Where a finished export artefact is stored. */
fun interface BuildOutput {
    /**
     * Persists [bytes] under [fileName] and returns a human-readable location
     * (for display), or throws when the write fails. Must not report success
     * for partial writes.
     */
    fun save(fileName: String, bytes: ByteArray): String
}

enum class BuildPhase { Idle, Running, Success, Failed }

/**
 * Runs the export pipeline off the UI thread and exposes its state to the
 * build screen.
 *
 * Rules this class enforces (and the UI relies on):
 *  - a build never reports success unless the artefact was written and its
 *    size/entry count were verified;
 *  - failures keep the exact error message and never overwrite a previous
 *    success silently;
 *  - every step is logged in plain language, in order.
 */
class BuildController(
    private val output: BuildOutput,
    private val openAsset: (String) -> ByteArray?,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    /** Invoked with the written file path so the shell can offer a share sheet. */
    private val onArtifactReady: (String) -> Unit = {},
) {
    var phase by mutableStateOf(BuildPhase.Idle)
        private set
    var currentStep by mutableStateOf("")
        private set
    var progress by mutableStateOf(0f)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var resultPath by mutableStateOf<String?>(null)
        private set
    var resultFile by mutableStateOf<String?>(null)
        private set
    var resultBytes by mutableStateOf(0L)
        private set
    var resultEntries by mutableStateOf(0)
        private set
    var resultScenes by mutableStateOf(0)
        private set
    var resultAssets by mutableStateOf(0)
        private set
    val log = androidx.compose.runtime.mutableStateListOf<String>()

    private fun append(level: ConsoleLevel, text: String) {
        val prefix = when (level) {
            ConsoleLevel.Info -> "···"
            ConsoleLevel.Success -> "OK "
            ConsoleLevel.Warning -> "WARN"
            ConsoleLevel.Error -> "ERROR"
        }
        log.add("$prefix $text")
    }

    fun reset() {
        phase = BuildPhase.Idle
        progress = 0f
        error = null
        resultPath = null
        log.clear()
    }

    /** Validates and exports the current project as a `.f2d` game bundle. */
    fun exportBundle(state: EditorState) {
        val project = state.project ?: return
        if (phase == BuildPhase.Running) return
        phase = BuildPhase.Running
        progress = 0.05f
        error = null
        resultPath = null
        log.clear()
        append(ConsoleLevel.Info, "Export started for '${project.name}'")
        scope.launch {
            val prepared: PreparedExport
            try {
                currentStep = "Validating game"
                progress = 0.15f
                val issues = GameExporter.validate(project)
                for (issue in issues) {
                    append(if (issue.fatal) ConsoleLevel.Error else ConsoleLevel.Warning, issue.message)
                }
                // Level review: report design problems in the same log the user
                // already reads, warning but not blocking the export.
                currentStep = "Reviewing levels"
                progress = 0.25f
                val reports = com.first2d.core.editor.LevelValidator.validateProject(project)
                for (report in reports) {
                    for (issue in report.errors) append(ConsoleLevel.Error, "${report.sceneName}: ${issue.message}")
                    for (issue in report.warnings) append(ConsoleLevel.Warning, "${report.sceneName}: ${issue.message}")
                }
                val designErrors = reports.sumOf { it.errors.size }
                if (designErrors > 0) {
                    append(ConsoleLevel.Warning, "$designErrors level design error(s); the bundle will still build")
                }
                prepared = GameExporter.prepare(project)
                append(ConsoleLevel.Success, "Validated ${prepared.sceneCount} scene(s), ${prepared.assets.size} asset(s)")
            } catch (e: ExportException) {
                fail(e.message ?: "Validation failed")
                return@launch
            } catch (e: Exception) {
                fail(e.message ?: "Validation failed")
                return@launch
            }

            append(ConsoleLevel.Info, "Preparing game bundle")
            currentStep = "Packaging project data"
            progress = 0.35f
            val fileName = GameBundle.fileNameFor(prepared)
            val buffer = ByteArrayOutputStream()
            val result = try {
                withContext(Dispatchers.IO) {
                    GameBundle.write(prepared, buffer, openAsset)
                }
            } catch (e: Exception) {
                fail("Packaging failed: ${e.message}")
                return@launch
            }

            currentStep = "Writing ${result.fileName}"
            progress = 0.7f
            val path = try {
                withContext(Dispatchers.IO) { output.save(result.fileName, buffer.toByteArray()) }
            } catch (e: Exception) {
                fail("Could not write the bundle: ${e.message}")
                return@launch
            }

            currentStep = "Verifying artefact"
            progress = 0.9f
            val written = buffer.size().toLong()
            if (written < 128L || result.entryCount < 3) {
                fail("Verification failed: bundle is too small to be valid (${written} bytes, ${result.entryCount} entries)")
                return@launch
            }

            progress = 1f
            phase = BuildPhase.Success
            resultPath = path
            resultFile = result.fileName
            resultBytes = written
            resultEntries = result.entryCount
            resultScenes = result.sceneCount
            resultAssets = result.assetCount
            append(ConsoleLevel.Success, "Bundle written: ${result.fileName} (${written / 1024} KB)")
            append(ConsoleLevel.Info, "Entries: ${result.entryCount} · scenes ${result.sceneCount} · assets ${result.assetCount}")
            append(ConsoleLevel.Warning, "Not an APK: Android packaging is the next milestone")
            state.success("Export completed: ${result.fileName}")
            runCatching { onArtifactReady(path) }
        }
    }

    /** Validates without exporting; used by the build screen's check card. */
    fun validateOnly(project: com.first2d.core.model.GameProject): List<BuildIssue> = GameExporter.validate(project)

    private fun fail(message: String) {
        phase = BuildPhase.Failed
        error = message
        progress = 0f
        append(ConsoleLevel.Error, message)
    }
}
