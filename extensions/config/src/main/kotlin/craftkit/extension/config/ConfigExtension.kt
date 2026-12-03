package craftkit.extension.config

import craftkit.api.extension.Extension
import craftkit.api.extension.ExtensionContext
import craftkit.api.extension.ExtensionFactory
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import java.util.concurrent.ConcurrentHashMap

/**
 * YAML configuration files of a module, stored in the module data folder.
 *
 * ```kotlin
 * val config = extension<ConfigExtension>()
 * val file = config.yaml()                       // config.yml, default copied from the module JAR
 * val greeting = file.getString("greeting", "Hello")
 *
 * @Serializable data class Settings(val greeting: String = "Hello", val maxHomes: Int = 3)
 * val settings: Settings = config.typed()        // decoded with kotlinx.serialization
 * ```
 *
 * One instance exists per module; it is released (and its cached files forgotten) when the module stops.
 */
class ConfigExtension internal constructor(
    private val context: ExtensionContext,
) : Extension {
    private val files = ConcurrentHashMap<String, ConfigFile>()

    /**
     * Returns the YAML file at [path] (relative to the module data folder), loading it on first access.
     *
     * When the module JAR contains a resource with the same path it is copied to the data folder if the
     * file does not exist yet, and its values are used as defaults for missing keys.
     */
    fun yaml(path: String = DEFAULT_FILE): ConfigFile {
        check(!context.resources().isClosed) { "ConfigExtension of module ${context.module().id()} is closed" }
        return files.computeIfAbsent(normalize(path)) { normalized -> ConfigFile.open(context.module(), normalized) }
    }

    /** Decodes the YAML file at [path] into [T] using [serializer] (unknown keys are ignored). */
    fun <T> typed(
        serializer: KSerializer<T>,
        path: String = DEFAULT_FILE,
    ): T = yaml(path).decode(serializer)

    override fun close() {
        files.clear()
    }

    private fun normalize(path: String): String {
        val normalized = path.replace('\\', '/').removePrefix("/")
        require(normalized.isNotBlank() && ".." !in normalized.split('/')) { "Invalid config path '$path'" }
        return normalized
    }

    companion object {
        /** Default configuration file name. */
        const val DEFAULT_FILE: String = "config.yml"
    }
}

/**
 * Reads the YAML file at [path] and decodes it into [T].
 *
 * ```kotlin
 * @Serializable data class Settings(val greeting: String = "Hello")
 * val settings = extension<ConfigExtension>().typed<Settings>()
 * ```
 */
inline fun <reified T> ConfigExtension.typed(path: String = ConfigExtension.DEFAULT_FILE): T = typed(serializer<T>(), path)

/** Decodes this file into [T] (see [ConfigFile.decode]). */
inline fun <reified T> ConfigFile.decode(): T = decode(serializer<T>())

/** JSON settings used to decode YAML trees: unknown keys are ignored, quoted numbers/booleans accepted. */
internal val ConfigJson: Json =
    Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

/** Creates [ConfigExtension] instances (registered through `META-INF/services`). */
class ConfigExtensionFactory : ExtensionFactory<ConfigExtension> {
    override fun type(): Class<ConfigExtension> = ConfigExtension::class.java

    override fun create(context: ExtensionContext): ConfigExtension = ConfigExtension(context)
}
