package craftkit.devhost

import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

/** Remembers retired class loaders so leaks (classes still referenced after reload) can be detected. */
class LeakTracker {
    data class Retired(
        val moduleId: String,
        val generation: Int,
        val retiredAt: Long,
        val ref: WeakReference<ClassLoader>,
    )

    private val retired = CopyOnWriteArrayList<Retired>()

    fun retire(loader: ModuleClassLoader) {
        retired += Retired(loader.moduleId, loader.generation, System.currentTimeMillis(), WeakReference(loader))
    }

    /** Requests a GC and returns generations that are still reachable. */
    fun check(forceGc: Boolean = true): List<Retired> {
        if (forceGc) {
            repeat(3) {
                System.gc()
                Thread.sleep(50)
            }
        }
        retired.removeIf { it.ref.get() == null }
        return retired.toList()
    }

    fun retiredCount(): Int = retired.size
}
