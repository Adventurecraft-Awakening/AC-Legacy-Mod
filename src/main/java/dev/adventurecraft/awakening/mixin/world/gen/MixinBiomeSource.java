package dev.adventurecraft.awakening.mixin.world.gen;

import dev.adventurecraft.awakening.common.AC_TerrainImage;
import dev.adventurecraft.awakening.extension.world.ExWorldProperties;
import dev.adventurecraft.awakening.extension.world.level.biome.ExBiomeSource;
import dev.adventurecraft.awakening.util.MathF;
import dev.adventurecraft.awakening.util.UnsafeUtil;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.synth.PerlinSimplexNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// TODO: pull out image-based biomes into a BiomeSource inheritor?

@Mixin(BiomeSource.class)
public abstract class MixinBiomeSource implements ExBiomeSource {

    @Shadow private PerlinSimplexNoise temperatureMap;
    @Shadow private PerlinSimplexNoise downfallMap;
    @Shadow private PerlinSimplexNoise noiseMap;

    @Shadow public double[] temperatures;
    @Shadow public double[] downfalls;
    @Shadow public double[] noises;
    @Shadow public Biome[] biomes;

    @Unique private Level level;
    @Unique private int prevX;
    @Unique private int prevZ;
    @Unique private int prevW;
    @Unique private int prevD;

    /** {@link #getTemperature}'s own cache, since its raw noise isn't {@link #temperatures}. */
    @Unique private double[] temperature;
    @Unique private int prevTempX;
    @Unique private int prevTempZ;
    @Unique private boolean prevTempValid;

    @Inject(
        method = "<init>(Lnet/minecraft/world/level/Level;)V",
        at = @At("TAIL")
    )
    private void init(Level world, CallbackInfo ci) {
        this.level = world;
    }

    @Environment(value = EnvType.CLIENT)
    @Overwrite
    public double getTemperature(int x, int z) {
        // Raw noise (other octaves, no remap), unlike the biome block's temperatures; computing
        // it into those would invalidate the biome cache.
        if (this.needsTempCacheUpgrade(x, z)) {
            this.temperature = this.temperatureMap.getRegion(this.temperature, x, z, 1, 1, 0.025f, 0.025f, 0.5);
            this.upgradeTempCache(x, z);
        }
        return this.temperature[0];
    }

    @Overwrite
    public double[] getTemperatureBlock(double[] temps, int x, int z, int w, int d) {
        boolean useImages = ((ExWorldProperties) this.level.levelData).getWorldGenProps().useImages;
        if (useImages) {
            return this.getTemperatureBlockFromImage(temps, x, z, w, d);
        }
        return this.getTemperatureBlockFromRegion(temps, x, z, w, d);
    }

    @Unique
    private double[] getTemperatureBlockFromRegion(double[] temps, int x, int z, int w, int d) {
        if (temps == null || temps.length < w * d) {
            temps = new double[w * d];
        }

        double[] noise = this.noises;
        temps = this.temperatureMap.getRegion(temps, x, z, w, d, 0.025F, 0.025F, 0.25D);
        noise = this.noiseMap.getRegion(noise, x, z, w, d, 0.25D, 0.25D, 0.5882352941176471D);
        this.noises = noise;

        for (int iX = 0; iX < w; ++iX) {
            for (int iZ = 0; iZ < d; ++iZ) {
                final int idx = iZ * w + iX;
                temps[idx] = getTemp(temps[idx], noise[idx]);
            }
        }
        return temps;
    }

    @Unique
    private static double getTemp(double temp, double noise) {
        double n0 = noise * 1.1D + 0.5D;
        double n1 = 0.01D;
        double n2 = 1.0D - n1;
        temp = (temp * 0.15D + 0.7D) * n2 + n0 * n1;
        temp = 1.0D - (1.0D - temp) * (1.0D - temp);
        temp = MathF.saturate(temp);
        return temp;
    }

    @Unique
    private double[] getTemperatureBlockFromImage(double[] temps, int x, int z, int w, int d) {
        if (temps == null || temps.length < w * d) {
            temps = new double[w * d];
        }

        for (int iX = 0; iX < w; ++iX) {
            for (int iZ = 0; iZ < d; ++iZ) {
                final int idx = iZ * w + iX;

                int infoX = x + iX;
                int infoZ = z + iZ;
                temps[idx] = AC_TerrainImage.getTerrainTemperature(infoX, infoZ);
            }
        }
        return temps;
    }

    @Override
    public short[] getTemperatureBlockF16(short[] temps, int x, int z, int w, int d) {
        boolean useImages = ((ExWorldProperties) this.level.levelData).getWorldGenProps().useImages;
        if (useImages) {
            return this.getTemperatureBlockFromImageF16(temps, x, z, w, d);
        }
        return this.getTemperatureBlockFromRegionF16(temps, x, z, w, d);
    }

    @Unique
    private short[] getTemperatureBlockFromRegionF16(short[] temps, int x, int z, int w, int d) {
        if (temps == null || temps.length < w * d) {
            temps = new short[w * d];
        }

        double[] temps64 = this.temperatures;
        double[] noise = this.noises;
        temps64 = this.temperatureMap.getRegion(temps64, x, z, w, d, 0.025F, 0.025F, 0.25D);
        noise = this.noiseMap.getRegion(noise, x, z, w, d, 0.25D, 0.25D, 0.5882352941176471D);
        this.temperatures = temps64;
        this.noises = noise;
        this.invalidateBiomeCache();

        for (int iX = 0; iX < w; ++iX) {
            for (int iZ = 0; iZ < d; ++iZ) {
                final int idx = iZ * w + iX;
                temps[idx] = Float.floatToFloat16((float) getTemp(temps64[idx], noise[idx]));
            }
        }
        return temps;
    }

    @Unique
    private short[] getTemperatureBlockFromImageF16(short[] temps, int x, int z, int w, int d) {
        if (temps == null || temps.length < w * d) {
            temps = new short[w * d];
        }

        for (int iX = 0; iX < w; ++iX) {
            for (int iZ = 0; iZ < d; ++iZ) {
                final int idx = iZ * w + iX;

                int infoX = x + iX;
                int infoZ = z + iZ;
                temps[idx] = Float.floatToFloat16(AC_TerrainImage.getTerrainTemperature(infoX, infoZ));
            }
        }
        return temps;
    }

    @Overwrite
    public Biome[] getBiomeBlock(int x, int z, int w, int d) {
        if (this.needsBiomeCacheUpgrade(x, z, w, d)) {
            this.biomes = this.getBiomeBlock(this.biomes, x, z, w, d);
            this.upgradeBiomeCache(x, z, w, d);
        }
        return this.biomes;
    }

    @Overwrite
    public Biome[] getBiomeBlock(Biome[] biomes, int x, int z, int w, int d) {
        // This overwrites the cached temperatures and downfalls; the cached overload re-validates.
        this.invalidateBiomeCache();
        boolean useImages = ((ExWorldProperties) this.level.levelData).getWorldGenProps().useImages;
        if (useImages) {
            return this.getBiomeBlockFromImage(biomes, x, z, w, d);
        }
        return this.getBiomeBlockFromRegion(biomes, x, z, w, d);
    }

    @Unique
    private Biome[] getBiomeBlockFromRegion(Biome[] biomes, int x, int z, int w, int d) {
        if (biomes == null || biomes.length < w * d) {
            biomes = new Biome[w * d];
        }

        double[] temps = this.temperatures;
        double[] humids = this.downfalls;
        double[] noise = this.noises;
        temps = this.temperatureMap.getRegion(temps, x, z, w, d, 0.025F, 0.025F, 0.25D);
        humids = this.downfallMap.getRegion(humids, x, z, w, d, 0.05F, 0.05F, 1.0D / 3.0D);
        noise = this.noiseMap.getRegion(noise, x, z, w, d, 0.25D, 0.25D, 0.5882352941176471D);
        this.temperatures = temps;
        this.downfalls = humids;
        this.noises = noise;

        for (int iX = 0; iX < w; ++iX) {
            for (int iZ = 0; iZ < d; ++iZ) {
                final int idx = iZ * w + iX;
                double temp;
                double humidity;

                double n0 = noise[idx] * 1.1D + 0.5D;
                double n1 = 0.01D;
                double n2 = 1.0D - n1;
                temp = (temps[idx] * 0.15D + 0.7D) * n2 + n0 * n1;
                n1 = 0.002D;
                n2 = 1.0D - n1;

                humidity = (humids[idx] * 0.15D + 0.5D) * n2 + n0 * n1;
                humidity = MathF.saturate(humidity);

                temp = 1.0D - (1.0D - temp) * (1.0D - temp);
                temp = MathF.saturate(temp);

                temps[idx] = temp;
                humids[idx] = humidity;
                biomes[idx] = Biome.getBiome(temp, humidity);
            }
        }
        return biomes;
    }

    @Unique
    private Biome[] getBiomeBlockFromImage(Biome[] biomes, int x, int z, int w, int d) {
        final int area = w * d;
        if (biomes == null || biomes.length < area) {
            biomes = new Biome[area];
        }

        double[] temps = this.temperatures;
        double[] humids = this.downfalls;
        if (temps == null || temps.length < area) {
            temps = new double[area];
            this.temperatures = temps;
        }
        if (humids == null || humids.length < area) {
            humids = new double[area];
            this.downfalls = humids;
        }

        for (int iX = 0; iX < w; ++iX) {
            for (int iZ = 0; iZ < d; ++iZ) {
                final int idx = iZ * w + iX;

                int infoX = x + iX;
                int infoZ = z + iZ;
                double temp = AC_TerrainImage.getTerrainTemperature(infoX, infoZ);
                double humidity = AC_TerrainImage.getTerrainHumidity(infoX, infoZ);

                temps[idx] = temp;
                humids[idx] = humidity;
                biomes[idx] = Biome.getBiome(temp, humidity);
            }
        }
        return biomes;
    }

    @Unique
    private boolean needsBiomeCacheUpgrade(int x, int z, int w, int d) {
        return this.prevX != x || this.prevZ != z || this.prevW < w || this.prevD < d;
    }

    @Unique
    private void upgradeBiomeCache(int x, int z, int w, int d) {
        this.prevX = x;
        this.prevZ = z;
        this.prevW = Math.max(this.prevW, w);
        this.prevD = Math.max(this.prevD, d);
    }

    @Unique
    private void invalidateBiomeCache() {
        this.prevW = 0;
        this.prevD = 0;
    }

    @Unique
    private boolean needsTempCacheUpgrade(int x, int z) {
        return !this.prevTempValid || this.prevTempX != x || this.prevTempZ != z;
    }

    @Unique
    private void upgradeTempCache(int x, int z) {
        this.prevTempX = x;
        this.prevTempZ = z;
        this.prevTempValid = true;
    }

    @Unique
    private void invalidateTempCache() {
        this.prevTempValid = false;
    }

    @Override
    public void doInit(
        Level level,
        PerlinSimplexNoise temperatureMap,
        PerlinSimplexNoise downfallMap,
        PerlinSimplexNoise noiseMap
    ) {
        this.level = level;
        this.temperatureMap = temperatureMap;
        this.downfallMap = downfallMap;
        this.noiseMap = noiseMap;
        this.invalidateTempCache();
        this.invalidateBiomeCache();
    }

    @Override
    public BiomeSource copy() {
        // Alloc empty instance to avoid expensive constructor,
        // and since the empty but protected constructor is annoying to access.
        var source = UnsafeUtil.allocateInstance(BiomeSource.class);
        ((ExBiomeSource) source).doInit(this.level, this.temperatureMap, this.downfallMap, this.noiseMap);
        return source;
    }
}

