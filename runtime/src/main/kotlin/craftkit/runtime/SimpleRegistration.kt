package craftkit.runtime

import craftkit.api.Registration
import java.util.concurrent.atomic.AtomicBoolean

/** [Registration] that runs [onClose] exactly once. */
open class SimpleRegistration(
    private val onClose: () -> Unit,
) : Registration {
    private val closed = AtomicBoolean(false)

    override fun close() {
        if (closed.compareAndSet(false, true)) onClose()
    }

    override fun isActive(): Boolean = !closed.get()

    companion object {
        /** A registration that is already inactive. */
        val NOOP: Registration = SimpleRegistration {}.also { it.close() }
    }
}
