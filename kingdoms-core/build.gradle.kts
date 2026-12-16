plugins { kotlin("jvm") }

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":engine"))
    implementation(project(":projects"))
    implementation(project(":runtime"))
    // Android provides org.json at runtime; never bundle a second copy in the APK.
    compileOnly("org.json:json:20240303")
    testImplementation("org.json:json:20240303")
    testImplementation(kotlin("test-junit"))
}

tasks.test {
    val assets = rootProject.file("kingdoms/src/main/assets")
    inputs.dir(assets)
    systemProperty("assets", assets)
    systemProperty("java.awt.headless", "true")
    systemProperty("screenshotDir", layout.buildDirectory.dir("screenshots").get().asFile.absolutePath)
}
