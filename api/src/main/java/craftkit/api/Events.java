package craftkit.api;

import java.util.function.Consumer;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;

/** Module scoped event listener registration. Listeners are removed when the module stops. */
public interface Events {

  /**
   * Listens to an event with {@link EventPriority#NORMAL} priority.
   *
   * @param type event class
   * @param handler handler invoked on the thread that fired the event
   * @param <E> event type
   * @return registration of the listener
   */
  default <E extends Event> Registration listen(Class<E> type, Consumer<? super E> handler) {
    return listen(type, EventPriority.NORMAL, false, handler);
  }

  /**
   * Listens to an event.
   *
   * @param type event class
   * @param priority Bukkit priority
   * @param ignoreCancelled skip cancelled events
   * @param handler handler invoked on the thread that fired the event
   * @param <E> event type
   * @return registration of the listener
   */
  <E extends Event> Registration listen(
      Class<E> type, EventPriority priority, boolean ignoreCancelled, Consumer<? super E> handler);
}
