// Shared Maven publication metadata for every CraftKit artifact.
plugins {
    `maven-publish`
}

publishing {
    publications.withType<MavenPublication>().configureEach {
        pom {
            name.set("CraftKit ${project.name}")
            description.set("CraftKit - hot-reloadable Kotlin framework for Paper plugins (${project.name})")
            url.set("https://github.com/kagemorikosame/craftkit")
            licenses {
                license {
                    name.set("MIT License")
                    url.set("https://opensource.org/licenses/MIT")
                }
            }
            developers {
                developer {
                    id.set("kagemorikosame")
                    name.set("kagemorikosame")
                }
            }
            scm {
                url.set("https://github.com/kagemorikosame/craftkit")
                connection.set("scm:git:https://github.com/kagemorikosame/craftkit.git")
            }
        }
    }
}
