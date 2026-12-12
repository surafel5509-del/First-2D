plugins { kotlin("jvm") }

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":engine"))
    implementation(project(":projects"))
    implementation("com.android.tools.build:apksig:8.9.2")
    testImplementation(kotlin("test-junit"))
    testImplementation("org.json:json:20240303")
}

tasks.test {
    dependsOn(":player:assembleRelease")
    val assets = rootProject.file("app/src/main/assets")
    val player = rootProject.file("player/build/outputs/apk/release/player-release-unsigned.apk")
    inputs.dir(assets)
    inputs.file(player)
    systemProperty("assets", assets)
    systemProperty("player", player)
}
