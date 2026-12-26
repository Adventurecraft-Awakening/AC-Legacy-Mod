package dev.adventurecraft.awakening.util;

import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.atomic.AtomicLong;

public class CustomForkJoinWorkerThreadFactory implements ForkJoinPool.ForkJoinWorkerThreadFactory {
    private String prefix;
    /** The pool creates workers from several threads at once. */
    private final AtomicLong counter = new AtomicLong();
    private int priority;

    public CustomForkJoinWorkerThreadFactory() {
        super();
    }

    public CustomForkJoinWorkerThreadFactory name(String prefix, long counter) {
        this.prefix = prefix;
        this.counter.set(counter);
        return this;
    }

    public CustomForkJoinWorkerThreadFactory priority(int priority) {
        this.priority = priority;
        return this;
    }

    public String nextName() {
        String name = this.prefix;
        if (name == null) {
            name = "Custom-ForkJoin";
        }
        if (this.counter.get() >= 0) {
            name = name + "-" + this.counter.getAndIncrement();
        }
        return name;
    }

    @Override
    public ForkJoinWorkerThread newThread(ForkJoinPool pool) {
        var thread = new Thread(pool);
        thread.setName(this.nextName());
        if (this.priority > 0) {
            thread.setPriority(this.priority);
        }
        return thread;
    }

    static class Thread extends ForkJoinWorkerThread {
        Thread(ForkJoinPool pool) {
            super(pool);
        }
    }
}