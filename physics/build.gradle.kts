plugins {
    kotlin("jvm")
    `java-library`
}

dependencies {
    api(project(":engine"))
    api(project(":systems"))
    api(libs.box2d)
    api(libs.gdx)
}
