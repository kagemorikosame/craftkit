package craftkit.sdk

import craftkit.api.StateStore
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** `var visits by state.int("visits")` - an Int persisted in the reload-surviving state. */
fun StateStore.int(
    key: String,
    default: Int = 0,
): ReadWriteProperty<Any?, Int> = delegate({ getInt(key, default) }, { put(key, it) })

fun StateStore.long(
    key: String,
    default: Long = 0,
): ReadWriteProperty<Any?, Long> = delegate({ getLong(key, default) }, { put(key, it) })

fun StateStore.double(
    key: String,
    default: Double = 0.0,
): ReadWriteProperty<Any?, Double> = delegate({ getDouble(key, default) }, { put(key, it) })

fun StateStore.boolean(
    key: String,
    default: Boolean = false,
): ReadWriteProperty<Any?, Boolean> = delegate({ getBoolean(key, default) }, { put(key, it) })

fun StateStore.string(
    key: String,
    default: String = "",
): ReadWriteProperty<Any?, String> = delegate({ getString(key, default) ?: default }, { put(key, it) })

private inline fun <T> delegate(
    crossinline read: () -> T,
    crossinline write: (T) -> Unit,
): ReadWriteProperty<Any?, T> =
    object : ReadWriteProperty<Any?, T> {
        override fun getValue(
            thisRef: Any?,
            property: KProperty<*>,
        ): T = read()

        override fun setValue(
            thisRef: Any?,
            property: KProperty<*>,
            value: T,
        ) = write(value)
    }
