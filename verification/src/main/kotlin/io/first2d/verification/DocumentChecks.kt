package io.first2d.verification

import io.first2d.editor.model.Document
import io.first2d.engine.*
import io.first2d.project.ProjectStore
import java.io.File

fun documentChecks() = suite("editor / multi-object transactions") {
    val doc = Document(ProjectStore(File(".")).load())
    check(doc.primary?.name == "Player")
    doc.select(1, true)
    doc.group("Test")
    doc.duplicate()
    check(doc.selected.size == 2 && doc.primary!!.name == "Main Camera copy")
    doc.undo(); check(doc.world[1]?.group == "Test")
    doc.redo(); doc.delete(); check(doc.selected.isEmpty())
    doc.select(2)
    doc.begin()
    for (i in 1..100) doc.primary!!.transform.x = i.toFloat()
    doc.finish(); doc.undo()
    check(doc.primary!!.transform.x == -204f)
    rejects { doc.edit { doc.primary!!.transform.scaleX = 0f } }
    check(doc.primary!!.transform.scaleX == 1f && !doc.editing)
    doc.addScene("Clone", true)
    check(doc.scene.name == "Clone" && doc.world[2] !== doc.project.scenes[0].entities[1])
    doc.undo(); check(doc.scene.name == "Sky Meadow")
}
