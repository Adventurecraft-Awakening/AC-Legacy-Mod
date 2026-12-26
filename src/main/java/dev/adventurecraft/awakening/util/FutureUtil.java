package dev.adventurecraft.awakening.util;

import dev.adventurecraft.awakening.ACMod;

import java.util.concurrent.*;

public final class FutureUtil {

    public static <V> V getOrElse(Future<V> future, V other) {
        if (future.isDone()) {
            try {
                return future.get(0, TimeUnit.NANOSECONDS);
            } catch (ExecutionException ex) {
                ACMod.LOGGER.error("Background task failed.", ex.getCause());
            } catch (InterruptedException | CancellationException | TimeoutException ignored) {
                // A done future has nothing to wait for, and a cancelled one has no value.
            }
        }
        return other;
    }
}
