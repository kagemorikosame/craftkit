package craftkit.devhost

import java.net.URL
import java.net.URLClassLoader
import java.nio.file.Path
import java.util.Collections
import java.util.Enumeration

/**
 * Class loader of one module generation.
 *
 * - Shared packages (JDK, Kotlin, CraftKit API/SDK/runtime, Paper/Bukkit, Adventure) always come from
 *   the DevHost so every generation links against the same types.
 * - Everything else is loaded from the module JAR first (child first), then from the class loaders of the
 *   modules it depends on (service contracts), then from the parent (other plugins' APIs).
 * - Resources are child first so `config.yml` resolves to the module's own file.
 */
class ModuleClassLoader(
    val moduleId: String,
    val generation: Int,
    jar: Path,
    parent: ClassLoader,
    private val dependencies: List<ModuleClassLoader>,
) : URLClassLoader("craftkit-$moduleId-gen$generation", arrayOf(jar.toUri().toURL()), parent) {
    override fun loadClass(
        name: String,
        resolve: Boolean,
    ): Class<*> {
        synchronized(getClassLoadingLock(name)) {
            val type =
                findLoadedClass(name)
                    ?: if (isShared(name)) {
                        parent.loadClass(name)
                    } else {
                        findOwn(name) ?: findInDependencies(name, HashSet()) ?: parent.loadClass(name)
                    }
            if (resolve) resolveClass(type)
            return type
        }
    }

    private fun findOwn(name: String): Class<*>? =
        synchronized(getClassLoadingLock(name)) {
            findLoadedClass(name) ?: try {
                findClass(name)
            } catch (_: ClassNotFoundException) {
                null
            }
        }

    private fun findInDependencies(
        name: String,
        visited: MutableSet<ModuleClassLoader>,
    ): Class<*>? {
        for (dependency in dependencies) {
            if (!visited.add(dependency)) continue
            val found = dependency.findOwn(name) ?: dependency.findInDependencies(name, visited)
            if (found != null) return found
        }
        return null
    }

    override fun getResource(name: String): URL? = findResource(name) ?: parent.getResource(name)

    override fun getResources(name: String): Enumeration<URL> {
        val all = Collections.list(findResources(name))
        all += Collections.list(parent.getResources(name))
        return Collections.enumeration(all.distinct())
    }

    override fun toString(): String = "ModuleClassLoader($moduleId#$generation)"

    companion object {
        private val SHARED_PREFIXES =
            listOf(
                "java.",
                "javax.",
                "jdk.",
                "sun.",
                "com.sun.",
                "kotlin.",
                "kotlinx.coroutines.",
                "kotlinx.serialization.",
                "craftkit.api.",
                "craftkit.runtime.",
                "craftkit.sdk.",
                "craftkit.devhost.",
                "org.bukkit.",
                "org.spigotmc.",
                "io.papermc.",
                "com.destroystokyo.paper.",
                "net.kyori.",
                "net.md_5.bungee.",
                "com.mojang.",
                "net.minecraft.",
                "org.slf4j.",
                "org.apache.logging.",
                "com.google.gson.",
                "com.google.common.",
                "org.yaml.snakeyaml.",
                "org.jetbrains.annotations.",
                "org.intellij.lang.annotations.",
            )

        fun isShared(name: String): Boolean = SHARED_PREFIXES.any(name::startsWith)
    }
}
