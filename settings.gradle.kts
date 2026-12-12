pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    // No JitPack repository: First2D implements its own 2D lighting (systems/Lighting.kt and
    // runtime/graphics/Lights.kt), so the box2dlights snapshot pin is gone.
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "First2D"
include(":engine", ":project", ":systems", ":assets", ":physics", ":scripting")
include(":runtime", ":editor", ":desktop", ":verification")
if (!providers.gradleProperty("jvmOnly").isPresent) include(":android")
