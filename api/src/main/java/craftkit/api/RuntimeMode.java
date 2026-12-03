package craftkit.api;

/** How the current module is being executed. */
public enum RuntimeMode {
  /** Loaded by CraftKit-DevHost with an isolated class loader; may be hot reloaded. */
  DEVELOPMENT,
  /** Bundled into an independent Paper plugin JAR; no DevHost required. */
  STANDALONE,
  /** Running inside a unit test harness (MockBukkit). */
  TEST
}
