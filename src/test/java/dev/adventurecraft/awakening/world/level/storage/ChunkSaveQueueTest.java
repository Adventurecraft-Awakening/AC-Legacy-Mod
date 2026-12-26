package dev.adventurecraft.awakening.world.level.storage;

import dev.adventurecraft.awakening.primitives.ChunkCoord;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(10)
class ChunkSaveQueueTest {

    private final ExecutorService executor = Executors.newFixedThreadPool(4);

    /** What the "disk" holds, and which versions can't be written to it. */
    private final Map<Long, Integer> disk = new ConcurrentHashMap<>();
    private final Set<Integer> failing = ConcurrentHashMap.newKeySet();
    private final List<Integer> attempts = new ArrayList<>();
    private final CountDownLatch start = new CountDownLatch(1);

    private final ChunkSaveQueue queue =
        new ChunkSaveQueue(this.executor, this::write, new ConcurrentHashMap<>());

    private void write(int x, int z, CompoundTag tag) throws Exception {
        this.start.await();
        int version = tag.getInt("version");
        synchronized (this.attempts) {
            this.attempts.add(version);
        }
        if (this.failing.contains(version)) {
            throw new IOException("Disk full");
        }
        this.disk.put(ChunkCoord.pack(x, z), version);
    }

    private static CompoundTag tag(int version) {
        var tag = new CompoundTag();
        tag.putInt("version", version);
        return tag;
    }

    @AfterEach
    void stop() {
        this.executor.shutdownNow();
    }

    @Test
    void failedSaveIsKeptAndRetriedByFlush() {
        this.start.countDown();
        this.failing.add(1);
        this.queue.save(-3, 5, tag(1));
        this.queue.flush();

        assertEquals(List.of(1, 1), this.attempts, "one save and one retry");
        assertEquals(1, this.queue.readFailed(-3, 5).getInt("version"));
        assertNull(this.queue.readFailed(5, -3));

        this.failing.clear();
        this.queue.flush();
        assertEquals(1, this.disk.get(ChunkCoord.pack(-3, 5)));
        assertTrue(this.queue.failed.isEmpty());
    }

    @Test
    void failedSaveDoesNotCancelLaterOnes() {
        this.failing.add(1);
        this.queue.save(0, 0, tag(1));
        this.queue.save(0, 0, tag(2));
        var pending = this.queue.getPending(0, 0);
        this.start.countDown();

        pending.join();
        assertEquals(List.of(1, 2), this.attempts);
        assertEquals(2, this.disk.get(0L));
        assertNull(this.queue.readFailed(0, 0));
    }

    @Test
    void keepsTheNewestFailure() {
        this.failing.addAll(List.of(1, 2));
        this.queue.save(0, 0, tag(1));
        this.queue.save(0, 0, tag(2));
        this.start.countDown();
        this.queue.flush();

        assertEquals(2, this.queue.readFailed(0, 0).getInt("version"));
    }

    @Test
    void flushWaitsForEverySaveWhenSomeFail() {
        for (int i = 0; i < 200; i++) {
            if (i % 3 == 0) {
                this.failing.add(i);
            }
            this.queue.save(i, 0, tag(i));
        }
        this.start.countDown();
        this.queue.flush();

        for (int i = 0; i < 200; i++) {
            assertNull(this.queue.getPending(i, 0));
            assertEquals(i % 3 != 0, this.disk.containsKey(ChunkCoord.pack(i, 0)));
            assertEquals(i % 3 == 0, this.queue.readFailed(i, 0) != null);
        }
    }

    @Test
    void waitingForASaveThatCannotBeKeptDoesNotThrow() {
        this.queue.save(0, 0, null);
        this.queue.save(0, 0, tag(2));
        var pending = this.queue.getPending(0, 0);
        this.start.countDown();

        pending.join();
        assertEquals(2, this.disk.get(0L));
    }
}
