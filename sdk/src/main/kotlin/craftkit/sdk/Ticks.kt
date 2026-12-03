package craftkit.sdk

import kotlin.time.Duration

/** A duration expressed in server ticks (20 ticks = 1 second at full TPS). */
@JvmInline
value class Ticks(
    val value: Long,
) {
    init {
        require(value >= 0) { "Ticks must not be negative: $value" }
    }

    override fun toString(): String = "${value}t"

    companion object {
        val ZERO = Ticks(0)
        const val PER_SECOND = 20L
    }
}

/** `20.ticks` */
val Int.ticks: Ticks get() = Ticks(toLong())

/** `20L.ticks` */
val Long.ticks: Ticks get() = Ticks(this)

/** Converts a [Duration] (e.g. `1.seconds`) to ticks, rounding down (minimum 0). */
fun Duration.toTicks(): Ticks = Ticks((inWholeMilliseconds / 50).coerceAtLeast(0))
