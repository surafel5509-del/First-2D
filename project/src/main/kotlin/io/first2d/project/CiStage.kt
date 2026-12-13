package io.first2d.project

import java.io.File

/**
 * Writes a project into the exact directory layout `android/build.gradle.kts` reads, so a build
 * host needs nothing but this tool and the project.
 *
 * This is the CI counterpart of the editor's "Stage Android export" and "Stage for CI" actions.
 * Every route ends in [Exporter.stage], and an archive is expanded with [Archive.unpack] first, so
 * a workflow cannot build through a second, weaker staging path.
 */
object CiStage {
    /**
     * Writes the staged layout into [destination] and returns the directory holding `project.json`.
     *
     * [source] is either a `.f2d` archive (what the editor's "Stage for CI" produces) or a project
     * directory (`samples/CloudHop`, or any checkout). An archive is expanded first, so both routes
     * end in the same [Exporter.stage] call and the same validation.
     */
    fun stage(source: File, destination: File): File {
        val store = when {
            source.isDirectory -> ProjectStore(source)
            source.isFile -> {
                require(source.length() in 1..Archive.MAX_BYTES) {
                    "Project archive is empty or larger than 256 MiB"
                }
                // The unpacked copy lives inside the stage, and the stage starts empty.
                val work = destination.resolve("project")
                require(!work.exists()) { "Stage already contains a project; use a clean directory" }
                source.inputStream().use { Archive.unpack(it, work) }
            }
            else -> error("No project at ${source.path}: expected a .f2d archive or a project directory")
        }
        return Exporter.stage(store.load(), store, destination)
    }
}
