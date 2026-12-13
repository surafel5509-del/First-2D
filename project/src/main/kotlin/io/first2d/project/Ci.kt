package io.first2d.project

import java.io.File

/**
 * Command line used by the Android CI workflow, and by anyone who wants to build without opening
 * the editor.
 *
 *     stage <project> <stage-dir>   write the layout android/ reads
 *
 * `<project>` is a `.f2d` archive or a project directory such as `samples/CloudHop`.
 *
 * Kept in the `project` module and free of libGDX so it runs on a plain JVM job with no display,
 * no emulator and no Android SDK — the staging half of a build is exactly as testable as the rest.
 */
object Ci {
    @JvmStatic
    fun main(args: Array<String>) {
        val code = run(args)
        if (code != 0) System.exit(code)
    }

    fun run(args: Array<String>): Int = when (args.firstOrNull()) {
        "stage" -> stage(args.drop(1))
        else -> {
            System.err.println("usage: Ci stage <archive.f2d|project-dir> <stage-dir>")
            2
        }
    }

    private fun stage(args: List<String>): Int {
        if (args.size != 2) {
            System.err.println("stage needs a project (.f2d or directory) and a destination directory")
            return 2
        }
        val source = File(args[0])
        val destination = File(args[1]).absoluteFile
        return try {
            // A stale stage would ship an old asset next to a new project, so it is removed first.
            if (destination.exists()) destination.deleteRecursively()
            destination.mkdirs()
            val data = CiStage.stage(source, destination)
            val project = Codec.decode(File(data, "project.json").readText())
            val settings = Exporter.parse(File(destination, "game.properties").readText())
            println("staged '${project.title}' (${project.scenes.size} scenes) into ${destination.path}")
            println("package=${settings.getProperty("packageId")} name=${settings.getProperty("appName")}")
            println("mainClass=io.first2d.android.GameActivity")
            0
        } catch (ex: IllegalArgumentException) {
            // Bad input is a user error, not a crash: one line, no stack trace.
            System.err.println("stage failed: ${ex.message}")
            1
        } catch (ex: Exception) {
            System.err.println("stage failed: $ex")
            ex.printStackTrace()
            1
        }
    }
}
