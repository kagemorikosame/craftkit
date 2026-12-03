package craftkit.gradle

import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import java.io.File
import java.io.Serializable

/** Build-time view of `craftkit.yml` (the runtime parses the same file with Bukkit's YAML). */
data class Descriptor(
    val id: String,
    val name: String,
    val version: String?,
    val main: String,
    val apiVersion: String,
    val description: String?,
    val authors: List<String>,
    val website: String?,
    val requiredPlugins: List<String>,
    val optionalPlugins: List<String>,
    val requiredModules: List<String>,
    val optionalModules: List<String>,
    val quality: Quality,
    val standalone: Boolean,
) : Serializable {
    data class Quality(
        val lintEnabled: Boolean = true,
        val lintOnSave: Boolean = false,
        val lintFailOnBuild: Boolean = true,
        val formatEnabled: Boolean = true,
        val formatOnSave: Boolean = false,
        val formatCheckOnBuild: Boolean = true,
        val testEnabled: Boolean = true,
        val testOnBuild: Boolean = true,
    ) : Serializable {
        companion object {
            private const val serialVersionUID = 1L
        }
    }

    /** Package of the main class, used as relocation root for bundled libraries. */
    val basePackage: String get() = main.substringBeforeLast('.', "craftkit.generated")

    companion object {
        private const val serialVersionUID = 1L

        fun read(file: File): Descriptor {
            require(file.isFile) { "CraftKit descriptor not found: $file" }
            val yaml = Yaml(SafeConstructor(LoaderOptions()))
            val root: Map<String, Any?> =
                file.reader(Charsets.UTF_8).use {
                    @Suppress("UNCHECKED_CAST")
                    yaml.load<Any?>(it) as? Map<String, Any?>
                } ?: error("$file is empty")
            return parse(root, file.path)
        }

        @Suppress("UNCHECKED_CAST")
        fun parse(
            root: Map<String, Any?>,
            source: String,
        ): Descriptor {
            fun section(
                map: Map<String, Any?>?,
                key: String,
            ): Map<String, Any?>? = map?.get(key) as? Map<String, Any?>

            fun strings(value: Any?): List<String> =
                when (value) {
                    null -> emptyList()
                    is List<*> -> value.filterNotNull().map { it.toString() }
                    else -> listOf(value.toString())
                }

            fun bool(
                map: Map<String, Any?>?,
                key: String,
                def: Boolean,
            ): Boolean = (map?.get(key) as? Boolean) ?: def

            val id = root["id"]?.toString() ?: error("$source: 'id' is required")
            require(id.matches(Regex("[a-z0-9][a-z0-9_-]*"))) { "$source: invalid id '$id' (lower-case letters, digits, '-', '_')" }
            val main = root["main"]?.toString() ?: error("$source: 'main' is required")
            val deps = section(root, "dependencies")
            val modules = deps?.get("modules")
            val (requiredModules, optionalModules) =
                when (modules) {
                    is Map<*, *> -> strings(modules["required"]) to strings(modules["optional"])
                    else -> strings(modules) to emptyList()
                }
            val quality = section(root, "quality")
            val lint = section(quality, "lint")
            val format = section(quality, "format")
            val test = section(quality, "test")
            return Descriptor(
                id = id,
                name = root["name"]?.toString() ?: id,
                version = root["version"]?.toString(),
                main = main,
                apiVersion = root["api-version"]?.toString() ?: "1.21",
                description = root["description"]?.toString(),
                authors = strings(root["authors"]).ifEmpty { strings(root["author"]) },
                website = root["website"]?.toString(),
                requiredPlugins = strings(deps?.get("required")),
                optionalPlugins = strings(deps?.get("optional")),
                requiredModules = requiredModules,
                optionalModules = optionalModules,
                quality =
                    Quality(
                        lintEnabled = bool(lint, "enabled", true),
                        lintOnSave = bool(lint, "run-on-save", false),
                        lintFailOnBuild = bool(lint, "fail-on-build", true),
                        formatEnabled = bool(format, "enabled", true),
                        formatOnSave = bool(format, "auto-format-on-save", false),
                        formatCheckOnBuild = bool(format, "check-on-build", true),
                        testEnabled = bool(test, "enabled", true),
                        testOnBuild = bool(test, "run-on-build", true),
                    ),
                standalone = bool(section(root, "build"), "standalone", true),
            )
        }
    }
}
