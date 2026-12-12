pluginManagement {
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
        exclusiveContent {
            forRepository { maven("https://jitpack.io") }
            filter { includeModule("com.github.libgdx", "box2dlights") }
        }
    }
}

rootProject.name = "First2D"
include(":engine", ":project", ":systems", ":assets", ":physics", ":scripting")
include(":runtime", ":editor", ":desktop", ":verification")
if (!providers.gradleProperty("jvmOnly").isPresent) include(":android")
