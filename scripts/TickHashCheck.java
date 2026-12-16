import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;

import java.util.HashSet;
import java.util.Set;
import java.util.Random;

/**
 * Compares vanilla's TickNextTickData hash with MixinTickNextTickData's on random positions in a
 * square world: distinct full hashes, and the time to add and then remove every entry in a
 * java.util.HashSet and in fastutil's ObjectOpenHashSet (default and 0.5 load factor), and a
 * LongOpenHashSet of packed keys (x and z 24 bits each, y 8, tile id 8).
 * <p>
 * Small sets are filled and emptied repeatedly, so every size does about 4M adds; times are ns per
 * entry (one add plus one remove).
 * <p>
 * Usage: java -cp fastutil.jar scripts/TickHashCheck.java [entries] [world width in blocks]
 */
public class TickHashCheck {

    record Entry(int x, int y, int z, int priority, boolean vanilla) {
        @Override
        public int hashCode() {
            if (vanilla) {
                return (x * 128 * 1024 + z * 128 + y) * 256 + priority;
            }
            long pos = ((long) x << 38) ^ ((long) z << 12) ^ (y & 0xFFF);
            return HashCommon.long2int(HashCommon.mix(pos)) ^ priority;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Entry e && e.x == x && e.y == y && e.z == z && e.priority == priority;
        }
    }

    static long pack(Entry e) {
        return ((long) e.x & 0xFFFFFF) << 40 | ((long) e.z & 0xFFFFFF) << 16 | (e.y & 0xFF) << 8 | (e.priority & 0xFF);
    }

    static void print(int round, boolean vanilla, String kind, int distinct, int hashes, long nanos, long ops) {
        System.out.printf(
            "round %d %-7s %-17s distinct entries %d, distinct hashes %d, add+remove %.1f ns/entry%n",
            round, vanilla ? "vanilla" : "mixed", kind, distinct, hashes, (double) nanos / ops);
    }

    public static void main(String[] args) {
        int count = args.length > 0 ? Integer.parseInt(args[0]) : 200_000;
        int width = args.length > 1 ? Integer.parseInt(args[1]) : 4096;
        int reps = Math.max(1, 4_000_000 / count);
        long ops = (long) reps * count;

        for (int round = 0; round < 5; round++) {
            for (boolean vanilla : new boolean[] {true, false}) {
                Entry[] entries = new Entry[count];
                var rng = new Random(1234);
                for (int i = 0; i < count; i++) {
                    int x = rng.nextInt(width) - width / 2;
                    int z = rng.nextInt(width) - width / 2;
                    // Gravel (13) and sand (12) are what decoration schedules.
                    entries[i] = new Entry(x, rng.nextInt(128), z, 12 + rng.nextInt(2), vanilla);
                }

                var hashes = new HashSet<Integer>();
                for (Entry e : entries) {
                    hashes.add(e.hashCode());
                }

                for (String kind : new String[] {"HashSet", "ObjectOpenHashSet", "ObjectOpen f=0.5"}) {
                    int distinct = 0;
                    long t0 = System.nanoTime();
                    for (int r = 0; r < reps; r++) {
                        Set<Entry> set = switch (kind) {
                            case "HashSet" -> new HashSet<>();
                            case "ObjectOpenHashSet" -> new ObjectOpenHashSet<>();
                            default -> new ObjectOpenHashSet<>(16, 0.5f);
                        };
                        for (Entry e : entries) {
                            set.add(e);
                        }
                        distinct = set.size();
                        for (Entry e : entries) {
                            set.remove(e);
                        }
                    }
                    long t1 = System.nanoTime();
                    print(round, vanilla, kind, distinct, hashes.size(), t1 - t0, ops);
                }

                if (!vanilla) {
                    int distinct = 0;
                    long t0 = System.nanoTime();
                    for (int r = 0; r < reps; r++) {
                        var set = new LongOpenHashSet();
                        for (Entry e : entries) {
                            set.add(pack(e));
                        }
                        distinct = set.size();
                        for (Entry e : entries) {
                            set.remove(pack(e));
                        }
                    }
                    long t1 = System.nanoTime();
                    print(round, vanilla, "LongOpenHashSet", distinct, hashes.size(), t1 - t0, ops);
                }
            }
        }
    }
}
