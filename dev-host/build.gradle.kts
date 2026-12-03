plugins {
    id("craftkit.kotlin")
}

description = "CraftKit-DevHost: Paper plugin that loads CraftKit modules with isolated class loaders and hot reloads them."

dependencies {
    implementation(project(":runtime"))
    implementation(project(":sdk"))
    implementation(libs.kotlinx.serialization.json)
    compileOnly(libs.paper.api)

    testImplementation(project(":testing"))
    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
}

tasks.processResources {
    val props = mapOf("version" to project.version)
    inputs.properties(props)
    filesMatching("plugin.yml") { expand(props) }
}

// The DevHost JAR is a self-contained Paper plugin: CraftKit API/SDK/runtime and Kotlin are bundled
// (not relocated) so hot-reloaded modules link against exactly these shared classes.
tasks.jar {
    archiveBaseName.set("CraftKit-DevHost")
    dependsOn(configurations.runtimeClasspath)
    from({
        configurations.runtimeClasspath
            .get()
            .filter { it.name.endsWith(".jar") }
            .map { zipTree(it) }
    }) {
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/versions/*/module-info.class", "module-info.class")
        exclude("META-INF/maven/**", "META-INF/*.kotlin_module")
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

// Consumers (the Gradle plugin) need only the fat JAR, not its dependencies.
publishing {
    publications.named<MavenPublication>("maven") {
        pom.withXml {
            val root = asNode()
            root
                .children()
                .filterIsInstance<groovy.util.Node>()
                .filter {
                    it.name().toString().endsWith(
                        "dependencies",
                    )
                }.forEach { root.remove(it) }
        }
    }
}
