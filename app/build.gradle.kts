plugins {
    id("com.android.application")
    kotlin("android")
}

android {
    namespace = "dev.first2d.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.first2d.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.2.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":engine"))
    implementation(project(":export"))
    implementation(project(":platform"))
    implementation(project(":runtime"))
    implementation(project(":projects"))
    implementation(project(":editor"))
}

// Only our standalone player is embedded. A game neither depends on nor distributes the editor.
val runtimeAssets = layout.buildDirectory.dir("generated/first2d/assets")
val bundlePlayer by tasks.registering(Sync::class) {
    dependsOn(":player:assembleRelease")
    from(rootProject.file("player/build/outputs/apk/release/player-release-unsigned.apk"))
    rename { "player.bin" }
    into(runtimeAssets)
}
android.sourceSets.getByName("main").assets.srcDir(runtimeAssets)
tasks.named("preBuild") { dependsOn(bundlePlayer) }
