plugins { kotlin("jvm") }

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":engine"))
    implementation(project(":export"))
    implementation(project(":runtime"))
    implementation(project(":projects"))
    testImplementation(kotlin("test-junit"))
    testImplementation("org.json:json:20240303")
}

tasks.test {
    val assets = rootProject.file("app/src/main/assets")
    inputs.dir(assets)
    systemProperty("assets", assets)
    systemProperty("java.awt.headless", "true")
}
