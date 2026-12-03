package com.example.economy

import com.example.economy.api.EconomyService
import craftkit.sdk.Completions
import craftkit.sdk.CraftModule
import craftkit.sdk.ticks
import org.bukkit.Bukkit
import org.bukkit.event.player.PlayerJoinEvent
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val STATE_KEY = "balances"
private const val START_BALANCE = 100.0

/** Balances kept in memory, handed to the next generation through the reload-surviving state. */
class Balances(
    initial: Map<String, Any>,
) : EconomyService {
    private val values = ConcurrentHashMap<UUID, Double>()

    init {
        initial.forEach { (k, v) -> values[UUID.fromString(k)] = (v as Number).toDouble() }
    }

    override fun balance(player: UUID): Double = values[player] ?: 0.0

    override fun deposit(
        player: UUID,
        amount: Double,
    ) {
        require(amount > 0) { "amount must be positive" }
        values.merge(player, amount, Double::plus)
    }

    override fun withdraw(
        player: UUID,
        amount: Double,
    ): Boolean {
        require(amount > 0) { "amount must be positive" }
        var ok = false
        values.compute(player) { _, current ->
            val balance = current ?: 0.0
            if (balance >= amount) {
                ok = true
                balance - amount
            } else {
                balance
            }
        }
        return ok
    }

    override fun currencySymbol(): String = "$"

    fun ensureAccount(player: UUID) {
        values.putIfAbsent(player, START_BALANCE)
    }

    fun snapshot(): Map<String, Double> = values.mapKeys { it.key.toString() }
}

class EconomyModule :
    CraftModule({
        val balances = Balances(state.getMap(STATE_KEY))

        fun format(amount: Double) = "${balances.currencySymbol()}${"%.2f".format(amount)}"

        provide<EconomyService>(balances)

        event<PlayerJoinEvent> { balances.ensureAccount(player.uniqueId) }

        command("balance", "bal", description = "Show your balance") {
            val target = arg(0)?.let { playerArg(0) } ?: player
            reply("<gold>${target.name}</gold><gray>: <green>${format(balances.balance(target.uniqueId))}")
        }

        command(
            "pay",
            description = "Send money to another player",
            usage = "/pay <player> <amount>",
            tabComplete = { if (args.size <= 1) Completions.onlinePlayers() else emptyList() },
        ) {
            val target = playerArg(0)
            val amount = doubleArg(1, "amount")
            if (amount <= 0) fail("Amount must be positive.")
            if (target == player) fail("You cannot pay yourself.")
            if (!balances.withdraw(player.uniqueId, amount)) fail("Insufficient funds.")
            balances.deposit(target.uniqueId, amount)
            reply("<green>Sent ${format(amount)} to ${target.name}.")
            target.sendMessage(craftkit.sdk.mm("<green>${player.name} sent you ${format(amount)}."))
        }

        commandGroup("eco", description = "Economy administration", permission = "economy.admin") {
            sub("give", usage = "<player> <amount>", tabComplete = { Completions.onlinePlayers() }) {
                val target = Bukkit.getOfflinePlayer(requireArg(0, "player"))
                balances.deposit(target.uniqueId, doubleArg(1, "amount"))
                reply("<green>New balance of ${target.name}: ${format(balances.balance(target.uniqueId))}")
            }
            sub("take", usage = "<player> <amount>", tabComplete = { Completions.onlinePlayers() }) {
                val target = Bukkit.getOfflinePlayer(requireArg(0, "player"))
                if (!balances.withdraw(target.uniqueId, doubleArg(1, "amount"))) fail("Insufficient funds.")
                reply("<green>New balance of ${target.name}: ${format(balances.balance(target.uniqueId))}")
            }
            sub("top", description = "Richest players") {
                balances
                    .snapshot()
                    .entries
                    .sortedByDescending { it.value }
                    .take(5)
                    .forEachIndexed { i, (id, amount) ->
                        val name = Bukkit.getOfflinePlayer(UUID.fromString(id)).name ?: id
                        reply("<yellow>#${i + 1}</yellow> $name <gray>- <green>${format(amount)}")
                    }
            }
        }

        // Keep the state store up to date so a hot reload (or crash) never loses balances.
        repeatTask(period = 100.ticks) { state.put(STATE_KEY, balances.snapshot()) }

        onEnable {
            server.onlinePlayers.forEach { balances.ensureAccount(it.uniqueId) }
            logger.info("Economy ready with ${balances.snapshot().size} account(s) (restored=${state.isRestored})")
        }

        onDisable { state.put(STATE_KEY, balances.snapshot()) }
    })
