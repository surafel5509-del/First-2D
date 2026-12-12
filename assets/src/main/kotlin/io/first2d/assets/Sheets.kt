package io.first2d.assets

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Pixmap
import java.io.File

/**
 * Reads pixels only for slicing decisions. Uses libGDX Pixmap so PNG/JPEG/WebP decoding matches
 * exactly what the renderer will see, and always disposes the native buffer.
 */
object Sheets {
    private fun open(file: File): Pixmap {
        require(file.isFile) { "Missing image ${file.path}" }
        val files = Gdx.files ?: throw IllegalStateException("Pixmap decoding needs the GDX filesystem")
        return Pixmap(files.absolute(file.absolutePath))
    }

    fun alphaOf(file: File): (Int, Int) -> Int {
        val pixmap = open(file)
        try {
            return { x, y -> if (x in 0 until pixmap.width && y in 0 until pixmap.height) pixmap.getPixel(x, y) and 0xff else 0 }
        } finally { pixmap.dispose() }
    }

    fun detect(file: File, minSize: Int = 4): List<io.first2d.engine.Frame> {
        val pixmap = open(file)
        try {
            return Slicing.automatic(pixmap.width, pixmap.height,
                { x, y -> pixmap.getPixel(x, y) and 0xff }, minSize)
        } finally { pixmap.dispose() }
    }

    fun grid(file: File, columns: Int, rows: Int): List<io.first2d.engine.Frame> {
        val pixmap = open(file)
        try { return Slicing.grid(pixmap.width, pixmap.height, columns, rows) }
        finally { pixmap.dispose() }
    }
}
