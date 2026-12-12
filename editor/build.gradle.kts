plugins {
    kotlin("jvm")
    `java-library`
}

dependencies {
    api(project(":runtime"))
    api(project(":assets"))
}
