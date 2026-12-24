package dev.adventurecraft.awakening.util;

import dev.adventurecraft.awakening.ACMainThread;
import dev.adventurecraft.awakening.ACMod;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Runs tasks on the main thread, for work that touches state only the main thread may use,
 * such as the chat. Any thread may call {@link #execute}; on the main thread the task runs at
 * once, from other threads it waits for the next {@link #runTasks}, which the game loop calls
 * once per frame.
 */
public final class MainThreadExecutor implements Executor {

    private final LinkedBlockingQueue<Runnable> queue = new LinkedBlockingQueue<>();

    /** Reused by {@link #runTasks} so a frame with tasks doesn't allocate a new list. */
    private final ArrayList<Runnable> running = new ArrayList<>();

    private static boolean isMainThread() {
        return Thread.currentThread() == ACMainThread.MAIN_THREAD;
    }

    public @Override void execute(@NotNull Runnable task) {
        Objects.requireNonNull(task);
        if (isMainThread()) {
            task.run();
        } else {
            this.queue.add(task);
        }
    }

    /**
     * Runs the tasks queued so far, in order. Tasks queued while these run wait for the next
     * call, so a task that queues another can't keep the frame from ending. A task that throws
     * is logged and the rest still run.
     */
    public void runTasks() {
        this.queue.drainTo(this.running);
        try {
            for (Runnable task : this.running) {
                try {
                    task.run();
                } catch (Exception e) {
                    ACMod.LOGGER.error("Main thread task failed.", e);
                }
            }
        } finally {
            this.running.clear();
        }
    }
}
