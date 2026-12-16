plugins {
    id("com.android.application")
    kotlin("android")
}

android {
    namespace = "dev.first2d.player"
    compileSdk = 35
    defaultConfig {
        // Fixed-capacity slots in the compiled manifest. See :export / PlayerResources.
        applicationId = "dev.first2d.generated." + "p".repeat(80)
        manifestPlaceholders["gameLabel"] = "First2DGame_" + "n".repeat(48)
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // GameBuilder replaces this fixed resource slot with a user-selected PNG at export time.
    buildTypes { getByName("release") { isCrunchPngs = false } }
}
kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":engine"))
    implementation(project(":projects"))
    implementation(project(":runtime"))
    implementation(project(":platform"))
}
