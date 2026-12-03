package craftkit.api;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Module scoped task scheduling. All tasks are cancelled (and running asynchronous tasks awaited
 * for a short grace period) when the module stops. Delays and periods are in server ticks.
 */
public interface Scheduler {

  /**
   * Runs on the server thread on the next tick.
   *
   * @param task task
   * @return task handle
   */
  Registration run(Runnable task);

  /**
   * Runs on the server thread after a delay.
   *
   * @param delayTicks delay in ticks
   * @param task task
   * @return task handle
   */
  Registration runLater(long delayTicks, Runnable task);

  /**
   * Runs repeatedly on the server thread.
   *
   * @param delayTicks initial delay in ticks
   * @param periodTicks period in ticks
   * @param task task
   * @return task handle
   */
  Registration runTimer(long delayTicks, long periodTicks, Runnable task);

  /**
   * Runs off the server thread. Never call non thread-safe Paper API from here.
   *
   * @param task task
   * @return task handle
   */
  Registration runAsync(Runnable task);

  /**
   * Runs repeatedly off the server thread.
   *
   * @param delayTicks initial delay in ticks
   * @param periodTicks period in ticks
   * @param task task
   * @return task handle
   */
  Registration runAsyncTimer(long delayTicks, long periodTicks, Runnable task);

  /**
   * Computes a value on the server thread (immediately if already on it).
   *
   * @param callable computation
   * @param <T> result type
   * @return future completed on the server thread
   */
  <T> CompletableFuture<T> callSync(Callable<T> callable);

  /**
   * Returns an executor running on the server thread, bound to the module lifetime.
   *
   * @return main thread executor
   */
  Executor mainThreadExecutor();

  /**
   * Returns an executor running off the server thread, bound to the module lifetime.
   *
   * @return async executor
   */
  Executor asyncExecutor();

  /**
   * Returns whether the caller is on the server (main) thread.
   *
   * @return {@code true} on the main thread
   */
  boolean isMainThread();
}
