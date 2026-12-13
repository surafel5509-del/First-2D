plugins {
    kotlin("jvm")
    `java-library`
}

dependencies {
    api(project(":engine"))
    api(libs.gdx)
}

// The Android CI workspace stages a committed .f2d through the same code the editor uses.
// Run with: ./gradlew :project:stageCi -Parchive=projects/CloudHop.f2d -PstageDir=build/ci/stage
tasks.register<JavaExec>("stageCi") {
    group = "build"
    description = "Expand a portable .f2d project into the layout android/ reads."
    mainClass.set("io.first2d.project.Ci")
    classpath = sourceSets["main"].runtimeClasspath
    // Without this, a relative -Parchive resolves against this module's directory and every
    // invocation from the repository root fails with "No project at samples/CloudHop".
    workingDir(rootProject.projectDir)
    val archive = providers.gradleProperty("archive")
    val stageDir = providers.gradleProperty("stageDir")
    doFirst {
        args = listOf("stage", rootProject.file(archive.get()).absolutePath, rootProject.file(stageDir.get()).absolutePath)
    }
}
