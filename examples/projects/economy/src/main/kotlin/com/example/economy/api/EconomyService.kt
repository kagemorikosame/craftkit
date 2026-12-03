package com.example.economy.api

import java.util.UUID

/**
 * Public contract of the Economy module. Other modules depend on this interface only
 * (`dependencies.modules: [economy]`), never on the implementation.
 */
interface EconomyService {
    fun balance(player: UUID): Double

    fun deposit(
        player: UUID,
        amount: Double,
    )

    /** Returns false when the balance is insufficient. */
    fun withdraw(
        player: UUID,
        amount: Double,
    ): Boolean

    fun currencySymbol(): String
}
