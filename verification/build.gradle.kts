plugins {
    kotlin("jvm")
    application
}

dependencies {
    implementation(project(":editor"))
    runtimeOnly("com.badlogicgames.gdx:gdx-platform:${libs.versions.gdx.get()}:natives-desktop")
    runtimeOnly("com.badlogicgames.gdx:gdx-box2d-platform:${libs.versions.gdx.get()}:natives-desktop")
}

application { mainClass.set("io.first2d.verification.MainKt") }

tasks.named<JavaExec>("run") { workingDir(rootProject.file("samples/CloudHop")) }

// The Android workflow runs the suites above Gradle's daemon on a hosted runner. There is no GL
// surface and no display, but the engine suites do not need one, so they run with --ci.
tasks.register<JavaExec>("ci") {
    group = "verification"
    description = "Runs the headless suites as the Android workflow does."
    mainClass.set("io.first2d.verification.MainKt")
    classpath = sourceSets["main"].runtimeClasspath
    workingDir(rootProject.file("samples/CloudHop"))
    args("--ci")
}
tasks.check { dependsOn(tasks.named("run")) }
