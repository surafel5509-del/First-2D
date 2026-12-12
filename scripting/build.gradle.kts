plugins {
    kotlin("jvm")
    `java-library`
}

dependencies {
    api(project(":engine"))
    api(project(":project"))
    api(project(":systems"))
    api(libs.luaj)
}
