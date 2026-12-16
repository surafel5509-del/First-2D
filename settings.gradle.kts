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
    }
}

rootProject.name = "First2D"
include(":app", ":engine", ":projects", ":editor", ":runtime", ":platform", ":player", ":export", ":kingdoms-core", ":kingdoms")
