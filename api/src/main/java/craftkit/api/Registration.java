package craftkit.api;

/**
 * Handle of something registered by a module (listener, command, task, service, ...).
 *
 * <p>Closing it is idempotent. All registrations are also closed automatically when the owning
 * module stops, so keeping the handle is only needed for early removal.
 */
public interface Registration extends AutoCloseable {

  /** Unregisters the resource. Calling it more than once has no effect. */
  @Override
  void close();

  /**
   * Returns whether the resource is still registered.
   *
   * @return {@code true} until {@link #close()} is called or the owner stops
   */
  boolean isActive();
}
