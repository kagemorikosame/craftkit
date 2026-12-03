package craftkit.runtime

import com.google.gson.GsonBuilder
import com.google.gson.ToNumberPolicy
import com.google.gson.reflect.TypeToken
import craftkit.api.StateStore
import java.util.Optional
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe [StateStore] that accepts only JSON compatible values, so a snapshot never references a
 * class of the module being unloaded. [toJson] / [fromJson] are used to hand state to the next generation
 * and to persist it on disk.
 */
class StateStoreImpl private constructor(
    private val values: ConcurrentHashMap<String, Any>,
    private val restored: Boolean,
) : StateStore {
    constructor() : this(ConcurrentHashMap(), false)

    override fun put(
        key: String,
        value: Any?,
    ) {
        if (value == null) values.remove(key) else values[key] = normalize(value, key)
    }

    override fun get(key: String): Optional<Any> = Optional.ofNullable(values[key])

    override fun getString(
        key: String,
        def: String?,
    ): String? = values[key]?.toString() ?: def

    override fun getInt(
        key: String,
        def: Int,
    ): Int = (values[key] as? Number)?.toInt() ?: def

    override fun getLong(
        key: String,
        def: Long,
    ): Long = (values[key] as? Number)?.toLong() ?: def

    override fun getDouble(
        key: String,
        def: Double,
    ): Double = (values[key] as? Number)?.toDouble() ?: def

    override fun getBoolean(
        key: String,
        def: Boolean,
    ): Boolean = values[key] as? Boolean ?: def

    override fun getUuid(key: String): Optional<UUID> =
        Optional.ofNullable(values[key]?.toString()?.let { runCatching { UUID.fromString(it) }.getOrNull() })

    @Suppress("UNCHECKED_CAST")
    override fun getMap(key: String): MutableMap<String, Any> = LinkedHashMap(values[key] as? Map<String, Any> ?: emptyMap())

    @Suppress("UNCHECKED_CAST")
    override fun getList(key: String): MutableList<Any> = ArrayList(values[key] as? List<Any> ?: emptyList())

    override fun remove(key: String) {
        values.remove(key)
    }

    override fun keys(): MutableSet<String> = values.keys.toMutableSet()

    override fun clear() = values.clear()

    override fun isRestored(): Boolean = restored

    /** Serialises the store to JSON. */
    fun toJson(): String = GSON.toJson(values)

    companion object {
        private val GSON =
            GsonBuilder()
                .setObjectToNumberStrategy(ToNumberPolicy.LONG_OR_DOUBLE)
                .serializeNulls()
                .create()
        private val MAP_TYPE = object : TypeToken<Map<String, Any>>() {}.type

        /** Restores a store from [toJson] output. */
        fun fromJson(json: String): StateStoreImpl {
            val parsed: Map<String, Any>? = GSON.fromJson(json, MAP_TYPE)
            val map = ConcurrentHashMap<String, Any>()
            parsed?.forEach { (k, v) -> map[k] = v }
            return StateStoreImpl(map, true)
        }

        private fun normalize(
            value: Any,
            path: String,
        ): Any =
            when (value) {
                is String, is Boolean -> {
                    value
                }

                is Int, is Long, is Short, is Byte -> {
                    (value as Number).toLong()
                }

                is Number -> {
                    value.toDouble()
                }

                is UUID -> {
                    value.toString()
                }

                is Enum<*> -> {
                    value.name
                }

                is Map<*, *> -> {
                    LinkedHashMap<String, Any?>().also { out ->
                        value.forEach { (k, v) ->
                            val key = (k as? String) ?: (k as? UUID)?.toString()
                            requireNotNull(key) { "State map '$path' has non string key: $k" }
                            out[key] = v?.let { normalize(it, "$path.$key") }
                        }
                    }
                }

                is Collection<*> -> {
                    value.mapIndexed { i, v -> v?.let { normalize(it, "$path[$i]") } }
                }

                else -> {
                    throw IllegalArgumentException(
                        "Unsupported state value at '$path': ${value.javaClass.name}. " +
                            "Only String, Number, Boolean, UUID, enums, List and Map are allowed.",
                    )
                }
            }
    }
}
