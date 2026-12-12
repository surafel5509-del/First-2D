package com.first2d.editor.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.first2d.core.model.AssetInfo
import com.first2d.editor.design.F2Icon
import com.first2d.editor.design.PrimaryButton
import com.first2d.editor.design.SecondaryButton
import com.first2d.editor.design.Space
import com.first2d.editor.design.f2d
import com.first2d.editor.state.BuildController
import com.first2d.editor.state.EditorState
import com.first2d.editor.ui.editor.SceneEditorScreen
import com.first2d.editor.ui.screens.AssetManagerScreen
import com.first2d.editor.ui.screens.BuildScreen
import com.first2d.editor.ui.screens.DashboardScreen
import com.first2d.editor.ui.screens.NewProjectScreen
import com.first2d.editor.ui.screens.SettingsScreen
import com.first2d.editor.ui.screens.WelcomeScreen
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign

/**
 * Routing for the whole editor.
 *
 * The app module owns the Activity and the platform wiring (storage, import
 * launchers, build output); this composable owns navigation and the shared
 * state. Keeping it here means the entire editor — every screen and transition —
 * is testable in Compose previews and unaffected by Activity concerns.
 */
@Composable
fun First2DApp(
    state: EditorState,
    buildController: BuildController,
    assets: AssetHost,
    onShareArtifact: (String) -> Unit = {},
) {
    var newProjectOpen by remember { mutableStateOf(false) }
    var assetManagerOpen by remember { mutableStateOf(false) }

    // First launch: show the dashboard if projects exist, welcome otherwise.
    LaunchedEffect(Unit) {
        state.refreshProjects()
    }

    BackHandler(enabled = assetManagerOpen || newProjectOpen) {
        if (assetManagerOpen) assetManagerOpen = false
        if (newProjectOpen) newProjectOpen = false
    }
    BackHandler(enabled = state.screen == EditorState.Screen.Editor && !assetManagerOpen && !newProjectOpen) {
        // A quick back press first leaves Play mode, then autosaves the project
        // and returns to the dashboard. It never silently discards work.
        if (state.playSession != null) state.stopPlay() else state.closeProject()
    }
    BackHandler(enabled = state.screen == EditorState.Screen.Build || state.screen == EditorState.Screen.Settings) {
        state.go(if (state.project != null) EditorState.Screen.Editor else EditorState.Screen.Dashboard)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(f2d.canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        AnimatedContent(
            targetState = state.screen to assetManagerOpen to newProjectOpen,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "screen",
        ) { target ->
            val (screenPair, newProject) = target
            val (screen, assetsOpen) = screenPair
            when {
                newProject -> NewProjectScreen(
                    state = state,
                    onCancel = { newProjectOpen = false },
                )
                assetsOpen -> AssetManagerScreen(
                    state = state,
                    onBack = { assetManagerOpen = false },
                    onImportImage = { assets.pickImage() },
                    thumbnails = { asset -> assets.thumbnail(asset) },
                )
                screen == EditorState.Screen.Welcome -> WelcomeScreen(
                    state = state,
                    onCreateProject = { newProjectOpen = true },
                )
                screen == EditorState.Screen.Dashboard -> DashboardScreen(
                    state = state,
                    onCreateProject = { newProjectOpen = true },
                )
                screen == EditorState.Screen.Editor -> SceneEditorScreen(
                    state = state,
                    onBack = { state.closeProject() },
                    onOpenBuild = { state.go(EditorState.Screen.Build) },
                    onOpenAssets = { assetManagerOpen = true },
                    onImportAsset = { assets.pickImage() },
                )
                screen == EditorState.Screen.Settings -> SettingsScreen(
                    state = state,
                    onBack = {
                        state.go(if (state.project != null) EditorState.Screen.Editor else EditorState.Screen.Dashboard)
                    },
                )
                screen == EditorState.Screen.Build -> BuildScreen(
                    state = state,
                    controller = buildController,
                    onBack = { state.go(EditorState.Screen.Editor) },
                    onShare = onShareArtifact,
                )
            }
        }

        // Project creation completes asynchronously; close the form when the
        // editor opens so the user lands directly in their new game.
        LaunchedEffect(state.screen) {
            if (state.screen == EditorState.Screen.Editor && newProjectOpen) {
                newProjectOpen = false
            }
        }
    }
}

/**
 * Platform services the editor needs from the app module.
 *
 * Keeping this an interface (rather than passing an Activity) lets the editor
 * be previewed and unit-tested with a fake host, and keeps the dependency
 * direction app -> editor only.
 */
interface AssetHost {
    /** Opens the system image picker; the app imports the result. */
    fun pickImage()

    /** Returns a preview bitmap for an asset, or null when not decodable. */
    fun thumbnail(asset: AssetInfo): Bitmap?
}
