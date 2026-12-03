package craftkit.runtime

import craftkit.api.ModuleContext
import craftkit.api.extension.Extension
import craftkit.api.extension.ExtensionContext
import craftkit.api.extension.ExtensionFactory
import java.util.ServiceConfigurationError
import java.util.ServiceLoader
import java.util.logging.Level
import java.util.logging.Logger

/** Discovers [ExtensionFactory] implementations on the module class path and creates them lazily. */
internal class ExtensionRegistry(
    private val classLoader: ClassLoader,
    private val scope: ResourceScopeImpl,
    private val logger: Logger,
) {
    private val factories: Map<Class<*>, ExtensionFactory<*>> by lazy { discover() }
    private val instances = LinkedHashMap<Class<*>, Extension>()
    private val creating = HashSet<Class<*>>()

    private fun discover(): Map<Class<*>, ExtensionFactory<*>> {
        val found = LinkedHashMap<Class<*>, ExtensionFactory<*>>()
        val iterator = ServiceLoader.load(ExtensionFactory::class.java, classLoader).iterator()
        while (hasNextSafely(iterator)) {
            try {
                val factory = iterator.next()
                found.putIfAbsent(factory.type(), factory)
            } catch (e: ServiceConfigurationError) {
                logger.log(Level.WARNING, "Could not load an extension factory", e)
            }
        }
        return found
    }

    private fun hasNextSafely(iterator: Iterator<*>): Boolean =
        try {
            iterator.hasNext()
        } catch (e: ServiceConfigurationError) {
            logger.log(Level.WARNING, "Could not list extension factories", e)
            false
        }

    fun available(): Set<Class<*>> = factories.keys

    @Synchronized
    fun <T : Extension> find(
        type: Class<T>,
        context: ModuleContext,
    ): T? {
        instances[type]?.let { return type.cast(it) }
        val factory = factories[type] ?: factories.entries.firstOrNull { type.isAssignableFrom(it.key) }?.value ?: return null
        check(creating.add(type)) { "Circular extension dependency involving ${type.name}" }
        try {
            val extensionScope = scope.child("extension:${type.simpleName}") as ResourceScopeImpl
            val instance = factory.create(ExtensionContext(context, extensionScope))
            extensionScope.register(instance)
            instances[type] = instance
            return type.cast(instance)
        } finally {
            creating.remove(type)
        }
    }
}
