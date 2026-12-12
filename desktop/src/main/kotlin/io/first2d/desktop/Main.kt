package io.first2d.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import io.first2d.editor.Host
import io.first2d.editor.Studio
import io.first2d.runtime.GameApplication
import java.io.File
import javax.swing.JFileChooser
import javax.swing.JOptionPane
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter

/**
 * Desktop development host. It gives the Android Studio the same capabilities through
 * desktop dialogs; nothing in the editor depends on these classes.
 */
fun main(args: Array<String>) {
    val config = Lwjgl3ApplicationConfiguration().apply {
        setTitle("First2D Studio")
        setWindowedMode(1440, 900)
        useVsync(true)
        setForegroundFPS(60)
        setWindowSizeLimits(720, 480, -1, -1)
    }
    when (args.firstOrNull()) {
        "game" -> Lwjgl3Application(GameApplication(), config)
        else -> Lwjgl3Application(Studio(DesktopHost(File(args.getOrNull(1) ?: defaultProjects()))), config)
    }
}

private fun defaultProjects(): String {
    val home = System.getProperty("user.home") ?: "."
    return File(home, "First2D").absolutePath
}

/** Dialogs must run on the AWT thread while Gdx keeps rendering. */
class DesktopHost(override val projects: File) : Host {
    init { projects.mkdirs() }

    override fun prompt(title: String, current: String, multiline: Boolean, submit: (String) -> Unit) {
        SwingUtilities.invokeLater {
            val field = javax.swing.JTextArea(current, if (multiline) 12 else 1, 46)
            field.lineWrap = multiline; field.wrapStyleWord = multiline
            val result = JOptionPane.showConfirmDialog(null, javax.swing.JScrollPane(field), title,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE)
            if (result == JOptionPane.OK_OPTION) {
                val value = field.text
                Gdx.app.postRunnable { submit(if (multiline) value else value.trim()) }
            }
        }
    }

    override fun pick(submit: (name: String, file: File) -> Unit) {
        SwingUtilities.invokeLater {
            val chooser = JFileChooser().apply {
                dialogTitle = "Import asset"
                fileSelectionMode = JFileChooser.FILES_ONLY
                isMultiSelectionEnabled = false
                fileFilter = FileNameExtensionFilter("First2D assets",
                    "png", "jpg", "jpeg", "webp", "atlas", "fnt", "wav", "ogg", "lua", "json", "frag")
            }
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                val file = chooser.selectedFile
                Gdx.app.postRunnable { submit(file.name, file) }
            }
        }
    }

    override fun share(file: File, name: String) {
        SwingUtilities.invokeLater {
            val chooser = JFileChooser().apply { dialogTitle = "Save $name"; selectedFile = File(name) }
            if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION && chooser.selectedFile != null) {
                file.copyTo(chooser.selectedFile, overwrite = true)
            }
        }
    }

    override fun stage(submit: (directory: File) -> Unit) {
        SwingUtilities.invokeLater {
            val chooser = JFileChooser().apply {
                dialogTitle = "Choose an empty export directory"
                fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            }
            if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION && chooser.selectedFile != null) {
                val target = chooser.selectedFile
                Gdx.app.postRunnable { submit(target) }
            }
        }
    }
}
