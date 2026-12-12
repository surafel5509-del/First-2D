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
        versionCode = 1
        versionName = "1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":engine"))
    implementation(project(":projects"))
    implementation(project(":runtime"))
    implementation(project(":platform"))
}
