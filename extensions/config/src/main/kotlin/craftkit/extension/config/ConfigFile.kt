package craftkit.extension.config

import craftkit.api.ModuleContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.bukkit.configuration.ConfigurationSection
import org.bukkit.configuration.file.YamlConfiguration
import java.nio.file.Files
import java.nio.file.Path

/**
 * A YAML file of a module, backed by Bukkit's [YamlConfiguration].
 *
 * ```kotlin
 * val file = extension<ConfigExtension>().yaml("messages.yml")
 * player.sendMessage(mm(file.getString("welcome", "<green>Welcome!")))
 * file.set("last-start", System.currentTimeMillis())
 * file.save()
 * ```
 *
 * The `get*` methods read the currently loaded content, then the default resource bundled in the module JAR,
 * then the `default` argument. Call [reload] after editing the file on disk.
 */
class ConfigFile private constructor(
    /** Absolute location of the file in the module data folder. */
    val file: Path,
    private val defaults: YamlConfiguration?,
) {
    /** Currently loaded configuration. Replaced by [reload]. */
    @Volatile
    var config: YamlConfiguration = load()
        private set

    /** Re-reads the file from disk. */
    fun reload(): ConfigFile {
        config = load()
        return this
    }

    /** Writes the current content to disk. */
    fun save(): ConfigFile {
        Files.createDirectories(file.toAbsolutePath().parent)
        config.save(file.toFile())
        return this
    }

    /** Converts the whole file (including defaults for missing keys) into a JSON tree. */
    fun toJson(): JsonElement = sectionToJson(config)

    /** Decodes the file into [T] with [serializer]. Unknown keys are ignored. */
    fun <T> decode(serializer: KSerializer<T>): T = ConfigJson.decodeFromJsonElement(serializer, toJson())

    /** `true` when [path] has a value (or a default). */
    fun contains(path: String): Boolean = config.contains(path)

    /** Raw value at [path]. */
    fun get(path: String): Any? = config.get(path)

    /** Raw value at [path] or [default]. */
    fun get(
        path: String,
        default: Any?,
    ): Any? = withDefault(path, default) { section, p, d -> section.get(p, d) }

    /** String at [path]. */
    fun getString(path: String): String? = config.getString(path)

    /** String at [path] or [default]. */
    fun getString(
        path: String,
        default: String,
    ): String = withDefault(path, default) { section, p, d -> section.getString(p, d) ?: d }

    /** Int at [path]. */
    fun getInt(
        path: String,
        default: Int = 0,
    ): Int = withDefault(path, default) { section, p, d -> section.getInt(p, d) }

    /** Long at [path]. */
    fun getLong(
        path: String,
        default: Long = 0,
    ): Long = withDefault(path, default) { section, p, d -> section.getLong(p, d) }

    /** Double at [path]. */
    fun getDouble(
        path: String,
        default: Double = 0.0,
    ): Double = withDefault(path, default) { section, p, d -> section.getDouble(p, d) }

    /** Boolean at [path]. */
    fun getBoolean(
        path: String,
        default: Boolean = false,
    ): Boolean = withDefault(path, default) { section, p, d -> section.getBoolean(p, d) }

    /** String list at [path] (empty when missing). */
    fun getStringList(path: String): List<String> = config.getStringList(path)

    /** Sub section at [path]. */
    fun getSection(path: String): ConfigurationSection? = config.getConfigurationSection(path)

    /** Keys of the root (or of [path]). */
    fun keys(
        path: String? = null,
        deep: Boolean = false,
    ): Set<String> = (if (path == null) config else getSection(path))?.getKeys(deep) ?: emptySet()

    /** Sets [path] to [value] in memory; call [save] to persist. */
    fun set(
        path: String,
        value: Any?,
    ) {
        config.set(path, value)
    }

    private inline fun <T> withDefault(
        path: String,
        default: T,
        read: (ConfigurationSection, String, T) -> T,
    ): T {
        val fallback = defaults?.let { read(it, path, default) } ?: default
        return read(config, path, fallback)
    }

    private fun load(): YamlConfiguration {
        val loaded = if (Files.exists(file)) YamlConfiguration.loadConfiguration(file.toFile()) else YamlConfiguration()
        defaults?.let { loaded.setDefaults(it) }
        return loaded
    }

    override fun toString(): String = "ConfigFile($file)"

    internal companion object {
        fun open(
            module: ModuleContext,
            path: String,
        ): ConfigFile {
            val defaults =
                module.resource(path)?.use { input ->
                    YamlConfiguration.loadConfiguration(input.reader(Charsets.UTF_8))
                }
            val file =
                if (defaults != null) {
                    module.saveDefaultResource(path)
                } else {
                    module.dataFolder().resolve(path)
                }
            return ConfigFile(file, defaults)
        }

        private fun sectionToJson(section: ConfigurationSection): JsonObject {
            val keys = LinkedHashSet<String>()
            section.defaultSection?.let { keys += it.getKeys(false) }
            keys += section.getKeys(false)
            return JsonObject(keys.associateWith { valueToJson(section.get(it)) })
        }

        private fun valueToJson(value: Any?): JsonElement =
            when (value) {
                null -> JsonNull
                is ConfigurationSection -> sectionToJson(value)
                is Map<*, *> -> JsonObject(value.entries.associate { (k, v) -> k.toString() to valueToJson(v) })
                is Iterable<*> -> JsonArray(value.map(::valueToJson))
                is Array<*> -> JsonArray(value.map(::valueToJson))
                is Boolean -> JsonPrimitive(value)
                is Number -> JsonPrimitive(value)
                else -> JsonPrimitive(value.toString())
            }
    }
}
