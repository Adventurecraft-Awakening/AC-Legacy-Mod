package dev.adventurecraft.awakening.common;

import dev.adventurecraft.awakening.extension.client.ExMinecraft;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.tile.Tile;

// TODO: define "global" constant for max light level

public class AC_PlayerTorch {

    static boolean torchActive;
    static float posX;
    static float posY;
    static float posZ;
    static int iX;
    static int iY;
    static int iZ;
    /// Whether the cache for the current position holds any light.
    static boolean cacheLit;

    final static float moveThreshold = 0.05F;
    final static int torchBrightness = 15;
    final static int range = torchBrightness * 2 + 1;
    final static float[] cache = new float[range * range * range];

    public static boolean isTorchActive() {
        return torchActive;
    }

    public static void setTorchState(Level world, boolean active) {
        if (torchActive != active) {
            torchActive = active;
            markBlocksDirty(world);
        }
    }

    public static void setTorchPos(Level world, float x, float y, float z) {
        double avgFrameTime = ((ExMinecraft) Minecraft.instance).getFrameTime();
        int updateRate = 1;
        if (avgFrameTime > 1 / 30.0) {
            updateRate = 3;
        }
        else if (avgFrameTime > 1 / 60.0) {
            updateRate = 2;
        }

        float dX = Math.abs(x - posX);
        float dY = Math.abs(y - posY);
        float dZ = Math.abs(z - posZ);
        if ((dX > moveThreshold || dY > moveThreshold || dZ > moveThreshold) &&
            (int) world.getTime() % updateRate == 0L) {
            // Sections lit at the old position keep their bright mesh unless they are rebuilt.
            markCachedAreaDirty(world);
            posX = x;
            posY = y;
            posZ = z;
            iX = Mth.floor(posX);
            iY = Mth.floor(posY);
            iZ = Mth.floor(posZ);
            markBlocksDirty(world);
        }
    }

    private static float getCachedTorchLight(int x, int y, int z) {
        int bX = x - iX + torchBrightness;
        int bY = y - iY + torchBrightness;
        int bZ = z - iZ + torchBrightness;
        if (bX >= 0 && bX < range && bY >= 0 && bY < range && bZ >= 0 && bZ < range) {
            return cache[bX * range * range + bY * range + bZ];
        }
        return 0.0F;
    }

    public static float getTorchLight(int x, int y, int z) {
        if (torchActive) {
            return getCachedTorchLight(x, y, z);
        }
        return 0.0F;
    }

    private static void markCachedAreaDirty(Level world) {
        if (!cacheLit) {
            return;
        }
        world.setTilesDirty(
            iX - torchBrightness, iY - torchBrightness, iZ - torchBrightness,
            iX + torchBrightness, iY + torchBrightness, iZ + torchBrightness);
    }

    private static void markBlocksDirty(Level world) {
        float baseX = (posX - (float) iX) - 0.5f;
        float baseY = (posY - (float) iY) - 0.5f;
        float baseZ = (posZ - (float) iZ) - 0.5f;
        int index = 0;
        boolean anyLit = false;

        final int range = torchBrightness;
        final float emission = torchBrightness;

        for (int rX = -range; rX <= range; ++rX) {
            int x = rX + iX;

            for (int rY = -range; rY <= range; ++rY) {
                int y = rY + iY;

                for (int rZ = -range; rZ <= range; ++rZ) {
                    int z = rZ + iZ;

                    // TODO: batch-get tiles, and maybe light?
                    int id = world.getTile(x, y, z);
                    float result = 0.0F;

                    // TODO: light blocking is not correct when not done as a flood-fill;
                    //       this results in way too much light, so compensate with some faked falloff
                    float fakeFalloffFactor = 1.5f;

                    float lightBlock = Tile.lightBlock[id];
                    if (lightBlock < emission) {
                        float xLight = Math.abs(rX - baseX);
                        float yLight = Math.abs(rY - baseY);
                        float zLight = Math.abs(rZ - baseZ);
                        float light = (xLight + yLight + zLight) + lightBlock * fakeFalloffFactor;

                        if (light <= emission) {
                            if (emission - light > world.getLightLevel(x, y, z)) {
                                world.sendTileUpdated(x, y, z);
                            }
                            result = emission - light;
                            anyLit |= result > 0.0F;
                        }
                    }
                    cache[index++] = result;
                }
            }
        }
        cacheLit = anyLit;
    }
}
