pluginManagement {
    resolutionStrategy {
        eachPlugin {
            // Declaring both com.android.application and com.android.library in the
            // root build would resolve AGP twice under conflicting classloaders;
            // routing both ids to the single AGP module keeps them in one classloader.
            when (requested.id.id) {
                "com.android.application", "com.android.library" ->
                    useModule("com.android.tools.build:gradle:${requested.version}")
                // The core module is JVM Kotlin; its plugin marker is not always
                // published alongside the Android plugin, so map it explicitly.
                "org.jetbrains.kotlin.jvm" ->
                    useModule("org.jetbrains.kotlin:kotlin-gradle-plugin:${requested.version}")
            }
        }
    }
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "First2D"
include(":core", ":renderer", ":editor", ":app")
