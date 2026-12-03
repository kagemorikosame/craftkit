plugins {
    id("craftkit.kotlin")
}

description = "CraftKit extension: chest menus (GUI) and an Adventure based ItemStack builder."

dependencies {
    api(project(":api"))
    compileOnly(libs.paper.api)

    testImplementation(project(":testing"))
    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
}
