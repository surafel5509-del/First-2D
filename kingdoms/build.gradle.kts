plugins {
    id("com.android.application")
    kotlin("android")
}

val supabaseUrl = (project.findProperty("KOW_SUPABASE_URL") as String?) ?: System.getenv("KOW_SUPABASE_URL") ?: ""
val supabaseAnonKey = (project.findProperty("KOW_SUPABASE_ANON_KEY") as String?) ?: System.getenv("KOW_SUPABASE_ANON_KEY") ?: ""
val keystorePath = System.getenv("KOW_KEYSTORE_PATH")
val keystorePass = System.getenv("KOW_KEYSTORE_PASSWORD")
val keyAlias = System.getenv("KOW_KEY_ALIAS")
val keyPass = System.getenv("KOW_KEY_PASSWORD")

android {
    namespace = "com.kingdomsofwar.game"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.kingdomsofwar.game"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        // Only public Supabase URL and publishable/anon key may ever be provided here.
        // Never inject service_role keys or private API secrets into an Android binary.
        buildConfigField("String", "SUPABASE_URL", "\"${supabaseUrl.replace("\"", "\\\"")}\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"${supabaseAnonKey.replace("\"", "\\\"")}\"")
    }

    buildFeatures {
        buildConfig = true
    }

    androidResources {
        noCompress += listOf("wav")
    }

    signingConfigs {
        if (!keystorePath.isNullOrBlank() && !keystorePass.isNullOrBlank() && !keyAlias.isNullOrBlank() && !keyPass.isNullOrBlank()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = keystorePass
                this.keyAlias = keyAlias
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        getByName("debug") {
            isDebuggable = true
        }
        getByName("release") {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.findByName("release")
        }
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
    implementation(project(":kingdoms-core"))
}
