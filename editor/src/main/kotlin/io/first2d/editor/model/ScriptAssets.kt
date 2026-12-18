package io.first2d.editor.model

import java.io.File
import java.nio.file.StandardOpenOption

/** Creation is deliberately limited to a single safe filename inside Assets/Scripts. */
object ScriptAssets {
    const val TEMPLATE = "-- Runs once when this object starts.\nfunction start()\nend\n\n-- Runs every frame.\nfunction update(dt)\nend\n"

    fun create(root: File, name: String): String {
        val base = name.trim().removeSuffix(".lua")
        require(base.matches(Regex("[A-Za-z_][A-Za-z0-9_-]{0,63}"))) {
            "Use a script name starting with a letter or underscore (letters, numbers, _ and - only)"
        }
        val assets = root.canonicalFile
        val dir = assets.resolve("Scripts").canonicalFile
        require(dir.startsWith(assets) && dir != assets) { "Scripts folder is outside assets" }
        require(dir.isDirectory || dir.mkdirs()) { "Cannot create Scripts folder" }
        val target = dir.resolve("$base.lua").canonicalFile
        require(target.parentFile == dir) { "Invalid script path" }
        java.nio.file.Files.newOutputStream(target.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use {
            it.write(TEMPLATE.toByteArray(Charsets.UTF_8))
        }
        return "Scripts/$base.lua"
    }
}
