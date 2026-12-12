plugins {
    kotlin("jvm")
    `java-library`
}

dependencies {
    api(project(":project"))
    api(project(":systems"))
    api(libs.gdx)
}
