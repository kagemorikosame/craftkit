package craftkit.runtime

import craftkit.api.Module
import craftkit.api.ModuleDescription
import java.util.logging.Level

/** Thrown when a module cannot be instantiated or enabled. */
class ModuleLoadException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * One generation of a module: instantiates the main class and drives enable / disable.
 * Shared by DevHost, the standalone bootstrap and the test harness.
 */
class ModuleInstance(
    val description: ModuleDescription,
    val classLoader: ClassLoader,
    private val host: ModuleHost,
    val state: StateStoreImpl,
    private val factory: () -> Module = { instantiate(description, classLoader) },
) {
    var context: ModuleContextImpl? = null
        private set
    private var module: Module? = null

    val isEnabled: Boolean get() = context != null

    /** Instantiates and enables the module. On failure every partial registration is rolled back. */
    fun enable() {
        check(context == null) { "Module ${description.id} is already enabled" }
        val instance = factory()
        val ctx = ModuleContextImpl(description, host, classLoader, state)
        val thread = Thread.currentThread()
        val previousLoader = thread.contextClassLoader
        try {
            thread.contextClassLoader = classLoader
            instance.enable(ctx)
        } catch (t: Throwable) {
            ctx.close()
            throw ModuleLoadException("Module '${description.id}' failed to enable: ${t.message ?: t.javaClass.simpleName}", t)
        } finally {
            thread.contextClassLoader = previousLoader
        }
        module = instance
        context = ctx
    }

    /** Disables the module and releases its resources. Never throws. */
    fun disable() {
        val ctx = context ?: return
        val instance = module
        val thread = Thread.currentThread()
        val previousLoader = thread.contextClassLoader
        try {
            thread.contextClassLoader = classLoader
            instance?.disable(ctx)
        } catch (t: Throwable) {
            ctx.logger().log(Level.SEVERE, "Error while disabling module", t)
        } finally {
            thread.contextClassLoader = previousLoader
            ctx.close()
            context = null
            module = null
        }
    }

    companion object {
        /** Loads and instantiates the main class (public no-arg constructor or Kotlin `object`). */
        fun instantiate(
            description: ModuleDescription,
            loader: ClassLoader,
        ): Module {
            val type = loadMainClass(description, loader)
            return try {
                val instanceField = runCatching { type.getField("INSTANCE") }.getOrNull()
                if (instanceField != null &&
                    java.lang.reflect.Modifier
                        .isStatic(instanceField.modifiers)
                ) {
                    instanceField.get(null) as Module
                } else {
                    type.getDeclaredConstructor().newInstance() as Module
                }
            } catch (e: ReflectiveOperationException) {
                throw ModuleLoadException("Cannot instantiate ${description.main}: ${e.cause?.message ?: e.message}", e)
            }
        }

        /** Validates that the main class exists and implements [Module] (DevHost pre-check). */
        fun loadMainClass(
            description: ModuleDescription,
            loader: ClassLoader,
        ): Class<*> {
            val type =
                try {
                    Class.forName(description.main, false, loader)
                } catch (e: ClassNotFoundException) {
                    throw ModuleLoadException("Main class ${description.main} of module '${description.id}' not found", e)
                } catch (e: LinkageError) {
                    throw ModuleLoadException("Main class ${description.main} could not be linked: ${e.message}", e)
                }
            if (!Module::class.java.isAssignableFrom(type)) {
                throw ModuleLoadException("${description.main} does not implement craftkit.api.Module")
            }
            return type
        }
    }
}
