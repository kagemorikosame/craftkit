plugins {
    id("craftkit.kotlin")
}

description = "Unit test harness for CraftKit modules (MockBukkit based)."

dependencies {
    api(project(":runtime"))
    api(project(":sdk"))
    api(libs.mockbukkit)
    compileOnly(libs.paper.api)
    testImplementation(libs.paper.api)
}
