package com.example.hello;

import com.example.economy.api.EconomyService;
import craftkit.api.Module;
import craftkit.api.ModuleContext;
import craftkit.api.ServiceRef;
import craftkit.api.command.CommandFailure;
import craftkit.api.command.CommandSpec;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;

/** Plain Java module: events, commands, scheduler, state and an optional service. */
public final class HelloJavaModule implements Module {

  @Override
  public void enable(ModuleContext context) {
    // Optional dependency on the Economy module: resolved lazily, survives its reloads.
    ServiceRef<EconomyService> economy = context.services().ref(EconomyService.class);

    context
        .events()
        .listen(
            PlayerJoinEvent.class,
            event -> {
              int greeted = context.state().getInt("greeted", 0) + 1;
              context.state().put("greeted", greeted);
              event
                  .getPlayer()
                  .sendMessage(
                      Component.text(
                          "Hello from Java! (" + greeted + " greetings so far)",
                          NamedTextColor.AQUA));
            });

    context
        .commands()
        .register(
            CommandSpec.builder(
                    "hellojava",
                    invocation -> {
                      if (!(invocation.sender() instanceof Player player)) {
                        throw new CommandFailure("Players only.");
                      }
                      String money =
                          economy
                              .find()
                              .map(e -> e.currencySymbol() + e.balance(player.getUniqueId()))
                              .orElse("(economy module not loaded)");
                      player.sendMessage(
                          Component.text("Hi " + player.getName() + ", balance: " + money));
                    })
                .aliases("hj")
                .description("Say hello (Java module)")
                .build());

    context
        .scheduler()
        .runTimer(
            20L * 60,
            20L * 60,
            () ->
                context
                    .logger()
                    .info("Greeted " + context.state().getInt("greeted", 0) + " players"));
  }
}
