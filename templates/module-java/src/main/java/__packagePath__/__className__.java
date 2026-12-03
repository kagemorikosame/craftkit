package {{package}};

import craftkit.api.Module;
import craftkit.api.ModuleContext;
import craftkit.api.command.CommandSpec;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.event.player.PlayerJoinEvent;

/** Module written in plain Java against the CraftKit API. */
public final class {{className}} implements Module {
  private static final String ID = "{{id}}";
  private static final String NAME = "{{name}}";

  @Override
  public void enable(ModuleContext context) {
    context.logger().info(NAME + " enabled (" + context.mode() + ")");

    context
        .events()
        .listen(
            PlayerJoinEvent.class,
            event -> {
              int joins = context.state().getInt("joins", 0) + 1;
              context.state().put("joins", joins);
              event
                  .getPlayer()
                  .sendMessage(
                      Component.text("Welcome! (join #" + joins + ")", NamedTextColor.GREEN));
            });

    context
        .commands()
        .register(
            CommandSpec.builder(
                    ID,
                    invocation ->
                        invocation.sender().sendMessage(Component.text("Hello from " + NAME + "!")))
                .description(NAME + " command")
                .build());

    context.scheduler().runTimer(0, 20L * 60, () -> context.logger().fine("one minute passed"));
  }

  @Override
  public void disable(ModuleContext context) {
    context.logger().info(NAME + " disabled");
  }
}
