plugins { kotlin("jvm") }

kotlin { jvmToolchain(17) }

repositories { mavenCentral() }

dependencies {
    implementation("org.luaj:luaj-jse:3.0.1")
    testImplementation(kotlin("test-junit"))
}
