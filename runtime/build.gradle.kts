plugins {
    kotlin("jvm")
    `java-library`
}

dependencies {
    api(project(":project"))
    api(project(":systems"))
    api(project(":assets"))
    api(project(":physics"))
    api(project(":scripting"))
    api(libs.ktx)
    implementation(libs.lights)
}
