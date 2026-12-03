plugins {
    id("craftkit.kotlin")
}

description = "CraftKit extension: permission registration and group checks (LuckPerms adapter)."

dependencies {
    api(project(":api"))
    compileOnly(libs.paper.api)
    compileOnly(libs.luckperms.api)

    testImplementation(project(":testing"))
    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
    testImplementation(libs.luckperms.api)
}
