// Convention for published Kotlin library modules.
plugins {
    id("craftkit.kotlin-base")
    id("craftkit.publishing")
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
        }
    }
}
