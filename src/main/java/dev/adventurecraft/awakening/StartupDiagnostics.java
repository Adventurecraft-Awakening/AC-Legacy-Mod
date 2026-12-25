package dev.adventurecraft.awakening;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Logs how long startup took before mods ran, and checks for a known cause of slow startup:
 * Log4j looks up this machine's hostname while starting (InetAddress.getLocalHost), and on macOS
 * that takes 5 s when the hostname is not in /etc/hosts.
 */
final class StartupDiagnostics {
    private static final Logger LOGGER = LoggerFactory.getLogger("AC");

    /**
     * When to repeat Log4j's lookup: InetAddress caches lookups for 30 s by default, so any earlier
     * check would only read Log4j's cached result.
     */
    private static final Duration CHECK_AFTER_START = Duration.ofSeconds(60);
    private static final long SLOW_LOOKUP_MS = 1000;

    private StartupDiagnostics() {
    }

    static void run() {
        Optional<Instant> start = ProcessHandle.current().info().startInstant();
        if (start.isEmpty()) {
            LOGGER.warn("The process start time is unknown; not timing startup");
            return;
        }
        LOGGER.info("Startup before mods took {} ms", Duration.between(start.get(), Instant.now()).toMillis());

        // On a daemon thread: the lookup can block for seconds, and must not keep the game open.
        Thread thread = new Thread(() -> checkHostnameLookup(start.get()), "AC hostname check");
        thread.setDaemon(true);
        thread.start();
    }

    private static void checkHostnameLookup(Instant start) {
        Duration wait = Duration.between(Instant.now(), start.plus(CHECK_AFTER_START));
        if (!wait.isNegative()) {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                // Nothing else interrupts this thread: the check is only being cancelled.
                Thread.currentThread().interrupt();
                return;
            }
        }

        long startNanos = System.nanoTime();
        try {
            InetAddress.getLocalHost();
        } catch (UnknownHostException e) {
            // Still timed below: a lookup that fails slowly delays startup just the same.
            LOGGER.warn("Looking up this machine's hostname failed", e);
        }
        long millis = (System.nanoTime() - startNanos) / 1_000_000;
        if (millis >= SLOW_LOOKUP_MS) {
            LOGGER.warn(
                "Looking up this machine's hostname took {} ms. Log4j makes the same lookup before the "
                    + "game window opens, so startup was about that much slower. Adding the hostname "
                    + "to /etc/hosts fixes it.",
                millis
            );
        } else {
            LOGGER.info("Looking up this machine's hostname took {} ms", millis);
        }
    }
}
