plugins {
    base
    alias(libs.plugins.kotlin) apply false
    // Declared here so the version is resolved once and applied by :android.
    alias(libs.plugins.android) apply false
}

subprojects {
    plugins.withId("org.jetbrains.kotlin.jvm") {
        extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension> {
            jvmToolchain(17)
        }
    }
}

tasks.check { dependsOn(":verification:check") }
