plugins {
    id("craftkit.kotlin")
}

description = "CraftKit extension: HikariCP connection pools bound to the module lifecycle."

dependencies {
    api(project(":api"))
    api(libs.hikari)
    api(libs.kotlinx.coroutines.core)
    compileOnly(libs.paper.api)

    testImplementation(project(":testing"))
    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
    testImplementation(libs.h2)
}
