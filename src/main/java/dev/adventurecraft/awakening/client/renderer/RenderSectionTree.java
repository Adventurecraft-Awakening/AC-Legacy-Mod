package dev.adventurecraft.awakening.client.renderer;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.renderer.Chunk;

import java.util.function.Consumer;

/**
 * The render sections around the camera, as regions of boxes of sections. Sections are allocated a
 * box column at a time while the column is within the render radius, keep their world position for
 * life, and are freed once the column is more than a box beyond the radius.
 */
public final class RenderSectionTree {

    /** Section columns per region side, the same as a McRegion file. */
    public static final int REGION_SECTIONS = 32;
    /** Sections per box side. */
    public static final int BOX_SECTIONS = 4;
    /** Sections in the height of the world (128 blocks). */
    public static final int HEIGHT_SECTIONS = 8;

    private static final int REGION_BOXES = REGION_SECTIONS / BOX_SECTIONS;
    private static final int HEIGHT_BOXES = HEIGHT_SECTIONS / BOX_SECTIONS;
    private static final int BOX_BLOCKS = BOX_SECTIONS * 16;

    @FunctionalInterface
    public interface SectionFactory {
        /** Makes a section whose minimum corner is at the given block coordinates. */
        Chunk create(int x, int y, int z);
    }

    public static final class Box {
        /** Box coordinates: block coordinates divided by {@link #BOX_BLOCKS}. */
        public final int bx, by, bz;
        /** Indexed by {@code (z * 4 + y) * 4 + x} within the box. */
        public final Chunk[] sections = new Chunk[BOX_SECTIONS * BOX_SECTIONS * BOX_SECTIONS];

        Box(int bx, int by, int bz) {
            this.bx = bx;
            this.by = by;
            this.bz = bz;
        }
    }

    private static final class Region {
        /** Indexed by {@code (z * HEIGHT_BOXES + y) * REGION_BOXES + x} within the region. */
        final Box[] boxes = new Box[REGION_BOXES * HEIGHT_BOXES * REGION_BOXES];
        int boxCount;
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

    private static long regionKey(int rx, int rz) {
        return ((long) rx << 32) | (rz & 0xFFFFFFFFL);
    }

    private static int boxIndex(int bx, int by, int bz) {
        return ((bz & (REGION_BOXES - 1)) * HEIGHT_BOXES + by) * REGION_BOXES + (bx & (REGION_BOXES - 1));
    }

    /** Returns the section at the given section coordinates, or null if it isn't allocated. */
    public Chunk get(int sx, int sy, int sz) {
        if (sy < 0 || sy >= HEIGHT_SECTIONS) {
            return null;
        }
        Region region = this.regions.get(regionKey(Math.floorDiv(sx, REGION_SECTIONS), Math.floorDiv(sz, REGION_SECTIONS)));
        if (region == null) {
            return null;
        }
        Box box = region.boxes[boxIndex(sx >> 2, sy >> 2, sz >> 2)];
        if (box == null) {
            return null;
        }
        return box.sections[((sz & 3) * BOX_SECTIONS + (sy & 3)) * BOX_SECTIONS + (sx & 3)];
    }

    /**
     * Allocates the box columns whose nearest point is within {@code radius} blocks of the camera
     * (horizontally), and frees those more than a box beyond it.
     */
    public void update(int cameraX, int cameraZ, int radius) {
        long allocSqr = (long) radius * radius;
        long freeRadius = radius + BOX_BLOCKS;
        long freeSqr = freeRadius * freeRadius;

        var regionIter = this.regions.values().iterator();
        while (regionIter.hasNext()) {
            Region region = regionIter.next();
            Box[] boxes = region.boxes;
            for (int i = 0; i < boxes.length; i++) {
                Box box = boxes[i];
                if (box == null || columnDistanceSqr(box.bx, box.bz, cameraX, cameraZ) <= freeSqr) {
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

        int minBx = Math.floorDiv(cameraX - radius, BOX_BLOCKS);
        int maxBx = Math.floorDiv(cameraX + radius, BOX_BLOCKS);
        int minBz = Math.floorDiv(cameraZ - radius, BOX_BLOCKS);
        int maxBz = Math.floorDiv(cameraZ + radius, BOX_BLOCKS);
        for (int bz = minBz; bz <= maxBz; bz++) {
            for (int bx = minBx; bx <= maxBx; bx++) {
                if (columnDistanceSqr(bx, bz, cameraX, cameraZ) > allocSqr) {
                    continue;
                }
                long key = regionKey(Math.floorDiv(bx, REGION_BOXES), Math.floorDiv(bz, REGION_BOXES));
                Region region = this.regions.get(key);
                if (region == null) {
                    region = new Region();
                    this.regions.put(key, region);
                }
                for (int by = 0; by < HEIGHT_BOXES; by++) {
                    int index = boxIndex(bx, by, bz);
                    if (region.boxes[index] == null) {
                        region.boxes[index] = this.allocBox(bx, by, bz);
                        region.boxCount++;
                    }
                }
            }
        }
    }

    /** Squared horizontal distance from a block position to the nearest point of a box column. */
    private static long columnDistanceSqr(int bx, int bz, int x, int z) {
        long dx = axisDistance(bx * BOX_BLOCKS, x);
        long dz = axisDistance(bz * BOX_BLOCKS, z);
        return dx * dx + dz * dz;
    }

    private static int axisDistance(int min, int pos) {
        if (pos < min) {
            return min - pos;
        }
        return Math.max(0, pos - (min + BOX_BLOCKS));
    }

    private Box allocBox(int bx, int by, int bz) {
        var box = new Box(bx, by, bz);
        for (int z = 0; z < BOX_SECTIONS; z++) {
            for (int y = 0; y < BOX_SECTIONS; y++) {
                for (int x = 0; x < BOX_SECTIONS; x++) {
                    int sx = bx * BOX_SECTIONS + x;
                    int sy = by * BOX_SECTIONS + y;
                    int sz = bz * BOX_SECTIONS + z;
                    box.sections[(z * BOX_SECTIONS + y) * BOX_SECTIONS + x] = this.factory.create(sx * 16, sy * 16, sz * 16);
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
