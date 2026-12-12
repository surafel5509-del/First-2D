import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.1.21"
}

group = "com.first2d"
version = "0.1.0"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// core is deliberately framework-free: pure Kotlin/JVM, so the whole engine
// model and the project file format can be exercised without an emulator.
tasks.register<JavaExec>("verifyCore") {
    group = "verification"
    description = "Runs the First2D core self-check suite on the JVM."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.first2d.core.verify.CoreChecksKt")
}
