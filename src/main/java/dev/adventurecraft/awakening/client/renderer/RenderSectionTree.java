package dev.adventurecraft.awakening.client.renderer;

import dev.adventurecraft.awakening.extension.ExClass_66;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.renderer.Chunk;

import java.util.ArrayList;
import java.util.function.Consumer;

/**
 * The render sections around the camera, as regions of boxes of sections. Sections are allocated a
 * box column at a time while the column is within the render radius, keep their world position for
 * life, and are freed once the column is more than a box beyond the radius.
 * <p>
 * World coordinates are {@code long}s and positions within a region or box are {@code int}s. Bounds
 * are whole blocks: a box or region spans from its minimum corner to that plus its size.
 */
public final class RenderSectionTree {

    /** Section columns per region side, the same as a McRegion file. */
    public static final int REGION_SECTIONS = 32;
    /** Sections per box side. */
    public static final int BOX_SECTIONS = 4;
    /** Sections in the height of the world (128 blocks). */
    public static final int HEIGHT_SECTIONS = 8;

    public static final int BOX_BLOCKS = BOX_SECTIONS * 16;
    public static final int REGION_BLOCKS = REGION_SECTIONS * 16;
    public static final int HEIGHT_BLOCKS = HEIGHT_SECTIONS * 16;

    private static final int REGION_BOXES = REGION_SECTIONS / BOX_SECTIONS;
    private static final int HEIGHT_BOXES = HEIGHT_SECTIONS / BOX_SECTIONS;

    @FunctionalInterface
    public interface SectionFactory {
        /** Makes a section whose minimum corner is at the given block coordinates. */
        Chunk create(int x, int y, int z);
    }

    public static final class Box {
        public final Region region;
        /** Minimum corner in blocks; the box is {@link #BOX_BLOCKS} on each side. */
        public final long x, y, z;
        /** Indexed by {@code (z * 4 + y) * 4 + x} within the box. */
        public final Chunk[] sections = new Chunk[BOX_SECTIONS * BOX_SECTIONS * BOX_SECTIONS];
        /** {@link #sections} sorted by distance as of {@link #sortEpoch}; filled by the renderer. */
        public Chunk[] sortedSections;
        /** The renderer's sort epoch that {@link #sortedSections} was sorted in. */
        public int sortEpoch = -1;
        /** Whether the box was in view at the last cull; its sections' flags are cleared when it leaves. */
        public boolean inView;
        /**
         * Bit {@code i} is set if {@code sortedSections[i]} is empty and not dirty, so cull can skip
         * it without touching it. Recomputed by the renderer when {@link #skipMaskStale}.
         */
        public long skipMask;
        /** Set by a section that may have become empty or non-empty, and when the sections are re-sorted. */
        public boolean skipMaskStale = true;

        Box(Region region, long x, long y, long z) {
            this.region = region;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        /** Squared distance from a block position to the box's centre. */
        public long centreDistanceSqr(long x, long y, long z) {
            long dx = this.x + BOX_BLOCKS / 2 - x;
            long dy = this.y + BOX_BLOCKS / 2 - y;
            long dz = this.z + BOX_BLOCKS / 2 - z;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    public static final class Region {
        /**
         * Minimum corner in blocks; the region is {@link #REGION_BLOCKS} wide and long and
         * {@link #HEIGHT_BLOCKS} high, from y 0.
         */
        public final long x, z;
        /** The renderer's cull result for the whole region this frame. */
        public int cullState;
        /** Indexed by {@code (z * HEIGHT_BOXES + y) * REGION_BOXES + x} within the region. */
        final Box[] boxes = new Box[REGION_BOXES * HEIGHT_BOXES * REGION_BOXES];
        int boxCount;

        Region(long x, long z) {
            this.x = x;
            this.z = z;
        }
    }

    private final Long2ObjectOpenHashMap<Region> regions = new Long2ObjectOpenHashMap<>();
    private final SectionFactory factory;
    private final Consumer<Chunk> onFree;
    private int sectionCount;
    /** Changes whenever a box is allocated or freed. */
    private int version;

    public RenderSectionTree(SectionFactory factory, Consumer<Chunk> onFree) {
        this.factory = factory;
        this.onFree = onFree;
    }

    public int sectionCount() {
        return this.sectionCount;
    }

    public int version() {
        return this.version;
    }

    /** Packs region coordinates (blocks divided by {@link #REGION_BLOCKS}) into a map key. */
    private static long regionKey(long rx, long rz) {
        return (Math.toIntExact(rx) & 0xFFFFFFFFL) << 32 | (Math.toIntExact(rz) & 0xFFFFFFFFL);
    }

    /** Index within its region of the box holding the given block coordinates. */
    private static int boxIndex(long x, long y, long z) {
        int bx = (int) Math.floorMod(x, REGION_BLOCKS) / BOX_BLOCKS;
        int by = (int) (y / BOX_BLOCKS);
        int bz = (int) Math.floorMod(z, REGION_BLOCKS) / BOX_BLOCKS;
        return (bz * HEIGHT_BOXES + by) * REGION_BOXES + bx;
    }

    /** Returns the section holding the given block coordinates, or null if it isn't allocated. */
    public Chunk get(long x, long y, long z) {
        if (y < 0 || y >= HEIGHT_BLOCKS) {
            return null;
        }
        Region region = this.regions.get(regionKey(Math.floorDiv(x, REGION_BLOCKS), Math.floorDiv(z, REGION_BLOCKS)));
        if (region == null) {
            return null;
        }
        Box box = region.boxes[boxIndex(x, y, z)];
        if (box == null) {
            return null;
        }
        int sx = (int) Math.floorMod(x, BOX_BLOCKS) >> 4;
        int sy = (int) Math.floorMod(y, BOX_BLOCKS) >> 4;
        int sz = (int) Math.floorMod(z, BOX_BLOCKS) >> 4;
        return box.sections[(sz * BOX_SECTIONS + sy) * BOX_SECTIONS + sx];
    }

    /**
     * Allocates the box columns whose nearest point is within {@code radius} blocks of the camera
     * (horizontally), and frees those more than a box beyond it.
     */
    public void update(long cameraX, long cameraZ, long radius) {
        long allocSqr = radius * radius;
        long freeRadius = radius + BOX_BLOCKS;
        long freeSqr = freeRadius * freeRadius;

        var regionIter = this.regions.values().iterator();
        while (regionIter.hasNext()) {
            Region region = regionIter.next();
            Box[] boxes = region.boxes;
            for (int i = 0; i < boxes.length; i++) {
                Box box = boxes[i];
                if (box == null || columnDistanceSqr(box.x, box.z, cameraX, cameraZ) <= freeSqr) {
                    continue;
                }
                this.freeBox(box);
                boxes[i] = null;
                region.boxCount--;
            }
            if (region.boxCount == 0) {
                regionIter.remove();
            }
        }

        long minX = Math.floorDiv(cameraX - radius, BOX_BLOCKS) * BOX_BLOCKS;
        long maxX = Math.floorDiv(cameraX + radius, BOX_BLOCKS) * BOX_BLOCKS;
        long minZ = Math.floorDiv(cameraZ - radius, BOX_BLOCKS) * BOX_BLOCKS;
        long maxZ = Math.floorDiv(cameraZ + radius, BOX_BLOCKS) * BOX_BLOCKS;
        for (long z = minZ; z <= maxZ; z += BOX_BLOCKS) {
            for (long x = minX; x <= maxX; x += BOX_BLOCKS) {
                if (columnDistanceSqr(x, z, cameraX, cameraZ) > allocSqr) {
                    continue;
                }
                long rx = Math.floorDiv(x, REGION_BLOCKS);
                long rz = Math.floorDiv(z, REGION_BLOCKS);
                long key = regionKey(rx, rz);
                Region region = this.regions.get(key);
                if (region == null) {
                    region = new Region(rx * REGION_BLOCKS, rz * REGION_BLOCKS);
                    this.regions.put(key, region);
                }
                for (long y = 0; y < HEIGHT_BLOCKS; y += BOX_BLOCKS) {
                    int index = boxIndex(x, y, z);
                    if (region.boxes[index] == null) {
                        region.boxes[index] = this.allocBox(region, x, y, z);
                        region.boxCount++;
                    }
                }
            }
        }
    }

    /** Squared horizontal distance from a block position to the nearest point of a box column. */
    private static long columnDistanceSqr(long minX, long minZ, long x, long z) {
        long dx = axisDistance(minX, x);
        long dz = axisDistance(minZ, z);
        return dx * dx + dz * dz;
    }

    private static long axisDistance(long min, long pos) {
        if (pos < min) {
            return min - pos;
        }
        return Math.max(0, pos - (min + BOX_BLOCKS));
    }

    private Box allocBox(Region region, long x, long y, long z) {
        var box = new Box(region, x, y, z);
        for (int sz = 0; sz < BOX_SECTIONS; sz++) {
            for (int sy = 0; sy < BOX_SECTIONS; sy++) {
                for (int sx = 0; sx < BOX_SECTIONS; sx++) {
                    // Vanilla sections hold int block coordinates.
                    Chunk section = this.factory.create(
                        Math.toIntExact(x + sx * 16L),
                        Math.toIntExact(y + sy * 16L),
                        Math.toIntExact(z + sz * 16L)
                    );
                    ((ExClass_66) section).ac$setRenderBox(box);
                    box.sections[(sz * BOX_SECTIONS + sy) * BOX_SECTIONS + sx] = section;
                }
            }
        }
        this.sectionCount += box.sections.length;
        this.version++;
        return box;
    }

    private void freeBox(Box box) {
        for (Chunk section : box.sections) {
            this.onFree.accept(section);
            ((ExClass_66) section).ac$setRenderBox(null);
        }
        this.sectionCount -= box.sections.length;
        this.version++;
    }

    /** Frees every section. */
    public void clear() {
        for (Region region : this.regions.values()) {
            for (Box box : region.boxes) {
                if (box != null) {
                    this.freeBox(box);
                }
            }
        }
        this.regions.clear();
    }

    public Iterable<Region> regions() {
        return this.regions.values();
    }

    /** Adds every allocated box to {@code boxes}. */
    public void collectBoxes(ArrayList<Box> boxes) {
        for (Region region : this.regions.values()) {
            for (Box box : region.boxes) {
                if (box != null) {
                    boxes.add(box);
                }
            }
        }
    }

    public void forEachSection(Consumer<Chunk> action) {
        for (Region region : this.regions.values()) {
            for (Box box : region.boxes) {
                if (box == null) {
                    continue;
                }
                for (Chunk section : box.sections) {
                    action.accept(section);
                }
            }
        }
    }
}
