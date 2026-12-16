package dev.adventurecraft.awakening.client.renderer;

import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.Deque;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Hands out blocks of native memory. Blocks from {@link MemoryUtil#memAlloc}
 * don't wait for GC like {@link ByteBuffer#allocateDirect} does.
 */
public class PoolingBlockAllocator implements BlockAllocator {

    private final Deque<ByteBuffer> deque;
    private final int capacity;
    private final int blockSize;

    public PoolingBlockAllocator(int blockSize, int capacity) {
        this.blockSize = blockSize;
        this.capacity = capacity;
        this.deque = new ConcurrentLinkedDeque<>();
    }

    @Override
    public int blockSize() {
        return this.blockSize;
    }

    @Override
    public ByteBuffer newBlock() {
        ByteBuffer buffer = this.deque.pollFirst();
        if (buffer != null) {
            return buffer;
        }
        return MemoryUtil.memAlloc(this.blockSize);
    }

    @Override
    public void returnBlock(ByteBuffer buffer) {
        if (buffer.capacity() != this.blockSize) {
            throw new IllegalArgumentException(
                "block of %d bytes does not originate from this allocator of %d-byte blocks".formatted(
                    buffer.capacity(),
                    this.blockSize
                ));
        }
        if (this.deque.size() >= this.capacity) {
            MemoryUtil.memFree(buffer);
            return;
        }
        buffer.clear();
        this.deque.push(buffer);
    }
}
