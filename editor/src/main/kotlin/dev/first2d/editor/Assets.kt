package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.*
import dev.first2d.projects.*
import dev.first2d.runtime.*

internal fun Workspace.assets(ui: Ui) = with(ui) {
    val area = modal("Assets", 664f, 434f) { sheet = null }
    val header = Box(area.x + 22f, area.y + 60f, area.w - 44f, 50f)
    val images = session.project.images
    assetTabs(ui, header)
    button(header.copy(x = header.right - 172f, w = 172f), if (importing) "Importing…" else "Import image",
        "upload", true) { importImage() }
    val list = Box(header.x, header.bottom + 12f, header.w, area.bottom - header.bottom - 34f)
    if (images.isEmpty()) {
        s.rect(list, Theme.bg, 12f)
        icon("images", list.translate(0f, -40f), Theme.muted, 38f)
        s.text("Add your own sprites", list.cx, list.cy + 10f, 18f, Theme.text, Weight.MEDIUM, Align.CENTER)
        s.text("PNG, JPEG and WebP   ·   Up to 1024 px after import", list.cx, list.cy + 41f,
            15f, Theme.muted, align = Align.CENTER)
    } else {
        scrollable(list, sheetScroll, images.size * 72f) { top ->
            images.asReversed().forEachIndexed { i, image ->
                val row = Box(list.x, top + i * 72, list.w - 8f, 68f)
                if (row.y < list.bottom && row.bottom > list.y) {
                    val preview = Box(row.x, row.cy - 28f, 56f, 56f)
                    s.rect(preview, Theme.elevated, 6f)
                    s.image(session.project.spritePath(image.id)!!, preview.inset(6f), Fit.CONTAIN, smooth = false)
                    label(image.name, preview.right + 16f, row.cy - 11f, row.w - 320f, 16f, weight = Weight.MEDIUM)
                    s.text("${image.width} × ${image.height}", preview.right + 16f, row.cy + 13f, 14f, Theme.muted)
                    val remove = Box(row.right - 44f, row.cy - 22f, 44f, 44f)
                    tool(remove, "trash-2", "Remove ${image.name}", size = 19f) {
                        if (session.project.usesImage(image.id))
                            studio.inform("This image is in use. Remove objects, tiles or prefabs first.")
                        else { pendingRemoval = image; sheet = Sheet.DELETE_IMAGE }
                    }
                    tool(remove.translate(-48f, 0f), "pencil", "Rename ${image.name}", size = 18f) {
                        studio.host.input("Image name", image.name) {
                            if (it.isBlank()) studio.inform("Enter an image name.") else session.renameImage(image, it.trim())
                        }
                    }
                    button(remove.translate(-188f, 0f).copy(w = 128f), "Add to scene", font = 15f) {
                        val scale = minOf(1f, 160f / maxOf(image.width, image.height))
                        insert(SpriteItem(image.id, image.name, maxOf(1f, scale * image.width), maxOf(1f, scale * image.height)))
                    }
                }
            }
        }
    }
}

private fun Workspace.importImage() {
    importing = true
    studio.host.pickImage { result ->
        val image = result?.getOrNull()
        if (image == null) {
            importing = false
            result?.exceptionOrNull()?.let { studio.inform(it.message ?: "Unable to load this image.") }
            studio.host.redraw()
        } else {
            val id = session.project.id
            studio.host.disk({ studio.store.saveImage(id, image) }) { write ->
                importing = false
                write.fold({ session.addImage(image.info); sheetScroll.reset() },
                    { studio.inform(it.message ?: "Image import failed.") })
                studio.host.redraw()
            }
        }
    }
}

internal fun Workspace.deleteImage(ui: Ui) = with(ui) {
    val image = pendingRemoval ?: return@with
    val area = modal("Remove image?", 412f, 190f) { sheet = Sheet.ASSETS }
    label(image.name, area.x + 24f, area.y + 82f, area.w - 48f)
    val remove = Box(area.right - 154f, area.bottom - 68f, 130f, 44f)
    button(remove.translate(-144f, 0f), "Cancel") { sheet = Sheet.ASSETS }
    button(remove, "Remove", danger = true) {
        session.removeImage(image); pendingRemoval = null; sheet = Sheet.ASSETS
    }
}
