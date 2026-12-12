package io.first2d.editor.model

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.files.FileHandle
import io.first2d.engine.*
import io.first2d.project.*
import java.io.File
import java.util.UUID

class Library(val root: File) {
    init { root.mkdirs() }
    fun recent() = root.listFiles().orEmpty().mapNotNull {
        val store = ProjectStore(it)
        if (store.document.isFile || store.backup.isFile) store else null
    }.sortedByDescending { it.document.lastModified() }

    fun destination(): File = root.resolve(UUID.randomUUID().toString())
    fun create(title: String, sample: Boolean): ProjectStore {
        val store = ProjectStore(destination())
        val project = if (sample) {
            val data = Codec.decode(Gdx.files.internal("project.json").readString("UTF-8"))
            copy(Gdx.files.internal("assets"), store.assets)
            data
        } else Project().apply {
            scenes.first().add("Main Camera").camera = Camera()
            scenes.first().add("Sprite").sprite = Sprite().apply { tint = "568fffff" }
        }
        project.title = title
        project.android.appName = title
        store.save(project)
        return store
    }

    private fun copy(source: FileHandle, target: File) {
        if (source.isDirectory) {
            target.mkdirs()
            for (child in source.list()) copy(child, target.resolve(child.name()))
        } else source.read().use { input -> target.outputStream().use { input.copyTo(it) } }
    }
}
