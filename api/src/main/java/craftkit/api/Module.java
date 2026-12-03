package craftkit.api;

/**
 * Entry point of a CraftKit module (one game feature / one plugin).
 *
 * <p>The same implementation runs inside the development host, where it can be hot reloaded, and
 * inside a standalone Paper plugin JAR. Every listener, command, task or service registered through
 * the {@link ModuleContext} is released automatically when the module is disabled.
 *
 * <p>Implementations must have a public no-argument constructor (a Kotlin {@code object} is also
 * accepted).
 */
public interface Module {

  /**
   * Called on the server thread when the module is enabled.
   *
   * @param context the module context, valid until {@link #disable(ModuleContext)} returns
   * @throws Exception any failure aborts enabling; registered resources are rolled back
   */
  void enable(ModuleContext context) throws Exception;

  /**
   * Called on the server thread before the module resources are released. Store data you want to
   * keep across hot reloads into {@link ModuleContext#state()} here.
   *
   * @param context the module context
   * @throws Exception failures are logged; resources are released regardless
   */
  default void disable(ModuleContext context) throws Exception {}
}
