import java.util.Properties

plugins {
    alias(libs.plugins.android)
    kotlin("android")
}

// The export companion writes only validated data and resources into this directory.
val stage = providers.gradleProperty("first2dStage").map { file(it) }.orNull
val game = Properties().apply {
    if (stage != null) stage.resolve("game.properties").inputStream().use { load(it) }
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
        getByName("main").jniLibs.srcDir(nativeOutput)
        getByName("editor").assets.srcDir(starter)
        getByName("game") {
            assets.srcDir(stage?.resolve("data") ?: starter)
            // The flavor's own res always ships: it carries the launcher icons, and resources from
            // several res roots are merged by AGP, so a staged values/strings.xml still wins.
            res.srcDir("src/game/res")
            if (stage != null) {
                manifest.srcFile(stage.resolve("AndroidManifest.xml"))
                res.srcDir(stage.resolve("res"))
            }
        }
    }
    androidResources { noCompress += listOf("ogg", "wav") }
    // Launcher icons live in the editor flavor's res tree; both flavors need them.
    sourceSets.getByName("main").res.srcDir("src/editor/res")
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
        from({ jars.files.map { zipTree(it) } }) {
            include("*.so")
            into(abi)
        }
    }
}
tasks.named("preBuild") { dependsOn(copyNatives) }
