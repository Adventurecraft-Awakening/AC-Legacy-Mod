package dev.adventurecraft.awakening.collections;

import java.util.NoSuchElementException;

/**
 * First-in, first-out queue of ints in a ring buffer that only grows. A queue that is reused keeps
 * its capacity between uses, unlike fastutil's {@code IntArrayFIFOQueue}, which halves its array
 * on dequeue once it is a quarter full.
 */
public final class IntFifoQueue {

    private int[] items;
    private int head;
    private int size;

    /**
     * @param capacity initial capacity, rounded up to a power of two
     */
    public IntFifoQueue(int capacity) {
        this.items = new int[Integer.highestOneBit(Math.max(capacity - 1, 1)) << 1];
    }

    public int size() {
        return this.size;
    }

    public boolean isEmpty() {
        return this.size == 0;
    }

    public void clear() {
        this.head = 0;
        this.size = 0;
    }

    public void enqueue(int value) {
        if (this.size == this.items.length) {
            this.grow();
        }
        this.items[(this.head + this.size) & (this.items.length - 1)] = value;
        this.size++;
    }

    public int dequeue() {
        if (this.size == 0) {
            throw new NoSuchElementException();
        }
        int value = this.items[this.head];
        this.head = (this.head + 1) & (this.items.length - 1);
        this.size--;
        return value;
    }

    private void grow() {
        int[] grown = new int[this.items.length * 2];
        for (int i = 0; i < this.size; i++) {
            grown[i] = this.items[(this.head + i) & (this.items.length - 1)];
        }
        this.items = grown;
        this.head = 0;
    }
}
