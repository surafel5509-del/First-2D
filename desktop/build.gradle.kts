plugins {
    kotlin("jvm")
    application
}

dependencies {
    implementation(project(":editor"))
    implementation(libs.lwjgl3)
    runtimeOnly("com.badlogicgames.gdx:gdx-platform:${libs.versions.gdx.get()}:natives-desktop")
    runtimeOnly("com.badlogicgames.gdx:gdx-box2d-platform:${libs.versions.gdx.get()}:natives-desktop")
}

application { mainClass.set("io.first2d.desktop.MainKt") }

tasks.named<JavaExec>("run") { workingDir(rootProject.file("samples/CloudHop")) }
