import java.util.Properties

plugins {
    alias(libs.plugins.android)
    kotlin("android")
}

// The engine modules are Kotlin 2.3 JVM targets; the Android module must compile at the same
// target or it refuses their newer metadata. Kotlin 2.3 removed the old kotlinOptions DSL.
kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

// The export companion writes only validated data and resources into this directory.
val stage = providers.gradleProperty("first2dStage").map { file(it) }.orNull
// The game flavor must never fall back to the starter sample: a build that silently shipped the
// wrong project would look successful. Configuration stays usable for the editor flavor; any game
// task is failed below when no project was staged.
val gameStage = stage ?: layout.buildDirectory.dir("first2d/missing-stage").get().asFile
val game = Properties().apply {
    val file = gameStage.resolve("game.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
val starter = rootProject.file("samples/CloudHop")
val nativeOutput = layout.buildDirectory.dir("generated/first2d/jniLibs")

android {
    namespace = "io.first2d.android"
    compileSdk = 36
    defaultConfig {
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    flavorDimensions += "application"
    productFlavors {
        create("editor") {
            dimension = "application"
            applicationId = "io.first2d.studio"
        }
        create("game") {
            dimension = "application"
            applicationId = game.getProperty("packageId", "io.first2d.cloudhop")
            versionCode = game.getProperty("versionCode", "1").toInt()
            versionName = game.getProperty("versionName", "1.0")
            manifestPlaceholders["orientation"] = game.getProperty("orientation", "sensorLandscape")
        }
    }
    sourceSets {
        getByName("main") {
            // AGP always needs a main manifest. It launches the Studio, which is what the editor
            // flavor builds; the game flavor replaces it wholesale with the staged manifest.
            manifest.srcFile("src/main/AndroidManifest.xml")
            jniLibs.srcDir(nativeOutput)
            // Launcher icons and the themes both manifests name live here, so no flavor repeats
            // them. app_name deliberately does not: each flavor supplies exactly one.
            res.srcDir("src/main/res")
            // The engine's built-in fonts, textures and icons are classpath resources on the JVM.
            // An APK has no classpath, so they must also exist as assets or every first-frame
            // lookup throws. Mounting the resource trees is what makes that true, for both
            // flavors, without copying the files into the repository a second time.
            assets.srcDir(rootProject.file("runtime/src/main/resources"))
            assets.srcDir(rootProject.file("editor/src/main/resources"))
        }
        getByName("editor") {
            assets.srcDir(starter)
            res.srcDir("src/editor/res")
            manifest.srcFile("src/editor/AndroidManifest.xml")
        }
        getByName("game") {
            assets.srcDir(stage?.resolve("data") ?: gameStage.resolve("data"))
            // The staged res carries the project's app name. A second values/strings.xml in the
            // flavor duplicates it and AGP fails the merge, so the flavor contributes only the
            // launcher icons from main and the theme it needs; values come from the stage alone.
            if (stage != null) {
                manifest.srcFile(stage.resolve("AndroidManifest.xml"))
                res.srcDir(stage.resolve("res"))
            }
        }
    }
    // Audio is streamed by the platform player, so it must stay uncompressed inside the archive.
    androidResources { noCompress += listOf("ogg", "wav") }

    // LuaJ includes optional JSE-only APIs. Only its core VM is referenced by First2D.
    buildTypes { release { isMinifyEnabled = false } }
}

dependencies {
    implementation(project(":runtime"))
    implementation(libs.androidBackend)
    add("editorImplementation", project(":editor"))
}

val copyNatives = tasks.register<Sync>("extractGameNatives") {
    into(nativeOutput)
}
for (abi in listOf("armeabi-v7a", "arm64-v8a", "x86_64")) {
    val jars = configurations.create("first2d_" + abi.replace('-', '_')) {
        isCanBeConsumed = false
        isTransitive = false
    }
    for (module in listOf("gdx-platform", "gdx-box2d-platform")) {
        dependencies.add(jars.name, "com.badlogicgames.gdx:$module:${libs.versions.gdx.get()}:natives-$abi")
    }
    copyNatives.configure {
        // Every packaged .so goes into the ABI directory AGP expects; a flat jniLibs root would
        // ship native libraries that never load.
        from({ jars.files.map { zipTree(it) } }) {
            include("*.so")
            into(abi)
        }
    }
}
tasks.named("preBuild") { dependsOn(copyNatives) }

// A game build without a staged project would produce an installable app with no content, so it is
// refused outright rather than assembled wrong. Editor builds are unaffected.
gradle.taskGraph.whenReady {
    val gameBuild = allTasks.any { task ->
        val name = task.name.lowercase()
        (name.startsWith("assemble") || name.startsWith("bundle")) &&
            (name.contains("game") || name.endsWith("release") || name.endsWith("debug")) &&
            !name.contains("editor")
    }
    if (gameBuild && stage == null) throw GradleException(
        "No project staged for the game flavor. Use Export -> Stage Android export in First2D, " +
            "then build with -Pfirst2dStage=<directory> (BuildRequest.arguments() passes it)."
    )
}
