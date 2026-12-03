package craftkit.runtime

import craftkit.api.Registration
import craftkit.api.ServiceRef
import craftkit.api.Services
import java.util.Optional
import java.util.function.Consumer

internal class ServicesImpl(
    private val owner: String,
    private val backend: ServiceBackend,
    private val scope: ResourceScopeImpl,
) : Services {
    override fun <T> provide(
        type: Class<T>,
        implementation: T,
    ): Registration {
        val registration = provideUnchecked(type, implementation as Any)
        return scope.track { registration.close() }
    }

    @Suppress("UNCHECKED_CAST")
    private fun provideUnchecked(
        type: Class<*>,
        implementation: Any,
    ): Registration = backend.provide(owner, type as Class<Any>, implementation)

    @Suppress("UNCHECKED_CAST")
    override fun <T> find(type: Class<T>): Optional<T> = Optional.ofNullable(backend.find(type as Class<Any>)) as Optional<T>

    override fun <T> ref(type: Class<T>): ServiceRef<T> =
        object : ServiceRef<T> {
            override fun type(): Class<T> = type

            override fun find(): Optional<T> = this@ServicesImpl.find(type)

            override fun toString(): String = "ServiceRef(${type.name})"
        }

    @Suppress("UNCHECKED_CAST")
    override fun <T> watch(
        type: Class<T>,
        listener: Consumer<Optional<T>>,
    ): Registration {
        val registration = backend.watch(type as Class<Any>) { listener.accept(Optional.ofNullable(it) as Optional<T>) }
        return scope.track { registration.close() }
    }
}
