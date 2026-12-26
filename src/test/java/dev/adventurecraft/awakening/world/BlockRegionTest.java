package dev.adventurecraft.awakening.world;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BlockRegionTest {

    /** Storage blocks saved by 0.6.0 hold their blocks by x, then z, then y, whatever the area's shape. */
    @Test
    void indexesCountUpByXThenZThenY() {
        int[][] sizes = {{1, 1, 1}, {7, 1, 1}, {1, 7, 1}, {1, 1, 7}, {5, 2, 3}, {2, 5, 3}, {3, 3, 2}};
        for (int[] size : sizes) {
            var min = new BlockPos(-3, 60, 9);
            var max = new BlockPos(-3 + size[0] - 1, 60 + size[1] - 1, 9 + size[2] - 1);
            var region = BlockRegion.fromMinMax(min, max);

            var indexes = new ArrayList<Integer>();
            region.forEachBlock(null, min, max, (r, _, index, x, y, z) -> {
                assertEquals(r.makeIndex(x + 3, y - 60, z - 9), index);
                return indexes.add(index);
            });
            assertEquals(IntStream.range(0, region.getBlockCount()).boxed().toList(), indexes);
        }
    }
}
