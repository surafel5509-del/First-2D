plugins {
    kotlin("jvm")
    `java-library`
}

dependencies {
    api(project(":engine"))
    api(libs.gdx)
}
