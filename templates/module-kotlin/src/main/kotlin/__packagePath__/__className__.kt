package {{package}}

import craftkit.sdk.CraftModule
import craftkit.sdk.int
import craftkit.sdk.sendRich
import craftkit.sdk.ticks
import org.bukkit.event.player.PlayerJoinEvent

class {{className}} :
    CraftModule({
        // Survives hot reloads (development.preserve-state).
        var joins by state.int("joins")

        onEnable {
            logger.info("{{name}} enabled ($mode)")
        }

        event<PlayerJoinEvent> {
            joins++
            player.sendRich("<green>Welcome, ${player.name}! <gray>(join #$joins)")
        }

        command("{{id}}", description = "{{name}} command") {
            reply("<gold>Hello from {{name}}!")
        }

        repeatTask(period = (20 * 60).ticks) {
            logger.fine("one minute passed")
        }

        onDisable {
            logger.info("{{name}} disabled")
        }
    })
