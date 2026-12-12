package io.first2d.verification

import io.first2d.engine.*
import io.first2d.project.*
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

fun projectChecks() = suite("project / serialization / archive") {
    val dir = Files.createTempDirectory("first2d").toFile()
    try {
        val store = ProjectStore(dir.resolve("source"))
        val project = Project("One")
        project.scenes.first().add("Hero").apply {
            body = RigidBody(Motion.DYNAMIC)
            sprite = Sprite("hero.png")
            animation = Animator().apply { clips[0].frames.add(Frame("A", 2, 3, 8, 8)) }
        }
        store.save(project)
        val shape = store.load().scenes.single().entities.single()
        check(shape.animation!!.clips[0].frames[0].y == 3 && shape.body!!.motion == Motion.DYNAMIC)
        project.title = "Two"
        store.save(project)
        store.document.writeText("not JSON")
        rejects { store.load() }
        rejects { store.save(project) }
        check(store.recover().title == "One")
        store.assets.resolve("hero.png").writeBytes(byteArrayOf(1, 2))
        val output = ByteArrayOutputStream()
        Archive.pack(store, output)
        val copy = Archive.unpack(output.toByteArray().inputStream(), dir.resolve("copy"))
        check(copy.assets.resolve("hero.png").length() == 2L && !copy.backup.exists())
        val attack = ByteArrayOutputStream()
        ZipOutputStream(attack).use { it.putNextEntry(ZipEntry("assets/../../outside.png")); it.write(1) }
        rejects { Archive.unpack(attack.toByteArray().inputStream(), dir.resolve("bad")) }
        check(!dir.resolve("outside.png").exists() && !dir.resolve("bad").exists())
        rejects { Codec.decode("""{"format":13,"scenes":[]}""") }
        rejects { Codec.decode("""{"format":1,"scenes":[{"class":"java.lang.String"}]}""") }
        rejects { Validation.asset("../outside") }
        rejects { Validation.polygon(floatArrayOf(1f,2f,1f,2f,3f,2f)) }
    } finally { dir.deleteRecursively() }
}
