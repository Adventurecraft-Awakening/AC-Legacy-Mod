package dev.adventurecraft.awakening.script;

import net.minecraft.client.model.Polygon;
import net.minecraft.client.model.geom.ModelPart;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.lwjgl.util.vector.Matrix4f;
import org.lwjgl.util.vector.Vector3f;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ScriptModelBlockbenchTest {

    private static final float[] FROM = {1, 2, 0.1F}, TO = {5, 8.5F, 2.1F};
    private static final float INFLATE = 0.5F;

    /** As in Blockbench, from {@code updateUV} of its cubes, and {@code setShape} for the order of the corners. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void cubeHasShapeAndTextureOfBlockbench(boolean mirror) throws ReflectiveOperationException {
        var model = new ScriptModelBlockbench(256, 128);
        // In the texture it is 4 x 6 x 2, although 2.1F - 0.1F is slightly less than 2.
        model.addCube(FROM[0], FROM[1], FROM[2], TO[0], TO[1], TO[2], 10, 20, INFLATE, mirror);
        var polygons = ModelPart.class.getDeclaredField("polygons");
        polygons.setAccessible(true);

        // Each side, and its part of the texture from the top left to the bottom right corner.
        float[] east = {10, 22, 12, 28}, west = {16, 22, 18, 28};
        var expected = new HashMap<>(Map.of(
            "+x", mirror ? west : east, "-x", mirror ? east : west,
            "-z", new float[] {12, 22, 16, 28}, "+z", new float[] {18, 22, 22, 28},
            "+y", new float[] {16, 22, 12, 20}, "-y", new float[] {20, 20, 16, 22}));
        for (Polygon face : (Polygon[]) polygons.get(model.boxes.getFirst())) {
            // Whether each corner is at the higher end of each axis.
            boolean[][] at = Arrays.stream(face.vertices).map(v -> {
                double[] pos = {-v.pos.x, v.pos.y, -v.pos.z};
                var high = new boolean[3];
                for (int i = 0; i < 3; i++) {
                    high[i] = pos[i] > (FROM[i] + TO[i]) / 2;
                    assertEquals(high[i] ? TO[i] + INFLATE : FROM[i] - INFLATE, pos[i], 1e-5);
                }
                return high;
            }).toArray(boolean[][]::new);
            int axis = 0;
            while (at[0][axis] != at[1][axis] || at[0][axis] != at[2][axis]) axis++;
            String side = (at[0][axis] ? "+" : "-") + "xyz".charAt(axis);
            float[] uv = expected.remove(side); // Fails below if a side comes twice.

            for (int i = 0; i < at.length; i++) {
                boolean isRight = switch (side) {
                    case "+x" -> !at[i][2];
                    case "-x" -> at[i][2];
                    case "-z" -> !at[i][0];
                    default -> at[i][0];
                };
                boolean isBottom = axis == 1 ? at[i][2] == side.equals("+y") : !at[i][1];
                int u = isRight != mirror ? 2 : 0, v = isBottom ? 3 : 1;
                // The trim moves each corner a tenth of a pixel towards the opposite one.
                assertArrayEquals(
                    new double[] {uv[u] + 0.1 * Math.signum(uv[2 - u] - uv[u]), uv[v] + 0.1 * Math.signum(uv[4 - v] - uv[v])},
                    new double[] {face.vertices[i].u * 256, face.vertices[i].v * 128}, 1e-3, side);
            }
        }
        assertEquals(Map.of(), expected);
    }

    @Test
    void boneIsLitAtItsCubes() {
        var root = new ScriptModel();
        root.setPosition(0, 64, 0);
        root.setRotation(90, 0, 0);
        var arm = new ScriptModelBlockbench();
        root.add(arm);
        arm.setPivot(5, 22, 0);
        arm.setRotation(0, 0, 90); // It now points to the side, at the height of the pivot.
        arm.addCube(4, 18, -2, 6, 22, 4, 0, 0, 0, false);
        arm.addCube(4, 6, -2, 6, 10, 4, 0, 0, 0, false);

        var matrix = new Matrix4f();
        arm.transform(1, matrix);
        var point = Matrix4f.transform(matrix, arm.lightPoint.x, arm.lightPoint.y, arm.lightPoint.z, new Vector3f());
        // The center of the cubes is 8 pixels below the pivot and at a Z of 1. Blockbench has X and Z the other way, so
        // the arm puts it at (-(5 + 8), 22, -1), which the root turns around Y.
        assertArrayEquals(new float[] {-1 / 16F, 64 + 22 / 16F, 13 / 16F}, new float[] {point.x, point.y, point.z}, 1e-4F);
    }
}
