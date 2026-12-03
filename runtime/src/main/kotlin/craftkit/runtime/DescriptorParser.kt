package craftkit.runtime

import craftkit.api.ModuleDescription
import org.bukkit.configuration.ConfigurationSection
import org.bukkit.configuration.file.YamlConfiguration

/** Parses `craftkit.yml` text into a [ModuleDescription]. */
object DescriptorParser {
    const val FILE_NAME = "craftkit.yml"

    fun parse(text: String): ModuleDescription {
        val yaml = YamlConfiguration()
        yaml.loadFromString(text)
        return parse(yaml)
    }

    fun parse(yaml: ConfigurationSection): ModuleDescription {
        val id = yaml.getString("id") ?: throw IllegalArgumentException("craftkit.yml: 'id' is required")
        val main = yaml.getString("main") ?: throw IllegalArgumentException("craftkit.yml: 'main' is required")
        val authors = yaml.getStringList("authors").ifEmpty { listOfNotNull(yaml.getString("author")) }
        val deps = yaml.getConfigurationSection("dependencies")
        val (requiredModules, optionalModules) =
            when {
                deps == null -> {
                    emptyList<String>() to emptyList()
                }

                deps.isConfigurationSection("modules") -> {
                    deps.getStringList("modules.required") to deps.getStringList("modules.optional")
                }

                else -> {
                    deps.getStringList("modules") to emptyList()
                }
            }
        return ModuleDescription(
            id,
            yaml.getString("name"),
            yaml.getString("version"),
            main,
            yaml.getString("api-version"),
            yaml.getString("description"),
            authors,
            yaml.getString("website"),
            deps?.getStringList("required").orEmpty(),
            deps?.getStringList("optional").orEmpty(),
            requiredModules,
            optionalModules,
            yaml.getBoolean("development.hot-reload", true),
            yaml.getBoolean("development.preserve-state", true),
        )
    }
}
