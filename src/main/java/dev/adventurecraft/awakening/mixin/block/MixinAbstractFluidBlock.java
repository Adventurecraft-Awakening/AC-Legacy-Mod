package dev.adventurecraft.awakening.mixin.block;

import com.llamalad7.mixinextras.sugar.Local;
import dev.adventurecraft.awakening.common.AC_DebugMode;
import dev.adventurecraft.awakening.common.AC_TerrainImage;
import dev.adventurecraft.awakening.common.Coord;
import dev.adventurecraft.awakening.extension.block.ExLiquidTile;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSource;
import net.minecraft.world.level.material.Material;
import net.minecraft.world.level.tile.LiquidTile;
import net.minecraft.world.level.tile.Tile;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LiquidTile.class)
public abstract class MixinAbstractFluidBlock extends Tile implements ExLiquidTile {

    protected MixinAbstractFluidBlock(int i, Material arg) {
        super(i, arg);
    }

    @Shadow
    protected abstract int getRenderedDepth(LevelSource source, int x, int y, int z);

    public int getFoliageColor(LevelSource var1, int var2, int var3, int var4) {
        if (AC_TerrainImage.isWaterLoaded()) {
            if (this.id == Tile.FLOWING_WATER.id || this.id == Tile.WATER.id) {
                return AC_TerrainImage.getWaterColor(var2, var4);
            }
        }
        return -1;
    }

    public boolean mayPick(int var1, boolean var2) {
        return AC_DebugMode.active && AC_DebugMode.isFluidHittable || var2 && var1 == 0;
    }

    public boolean mayPick() {
        return AC_DebugMode.active && AC_DebugMode.isFluidHittable;
    }

    @Redirect(
        method = "fizz",
        at = @At(
            value = "INVOKE",
            target = "Ljava/lang/Math;random()D",
            remap = false
        )
    )
    private double useFastRandomInFizz(@Local(argsOnly = true) Level level) {
        return level.random.nextFloat();
    }

    @Override
    public Coord ac$getFlowOffset(LevelSource level, int x, int y, int z) {
        int d_x = 0;
        int d_y = 0;
        int d_z = 0;
        int w = this.getRenderedDepth(level, x, y, z);

        for (int i = 0; i < 4; i++) {
            int m_x = x;
            int m_y = y;
            int m_z = z;

            if (i == 0) {
                m_x--;
            }
            if (i == 1) {
                m_z--;
            }
            if (i == 2) {
                m_x++;
            }
            if (i == 3) {
                m_z++;
            }

            int m_w = this.getRenderedDepth(level, m_x, m_y, m_z);
            if (m_w < 0) {
                if (!level.getMaterial(m_x, m_y, m_z).blocksMotion()) {
                    m_w = this.getRenderedDepth(level, m_x, m_y - 1, m_z);
                    if (m_w >= 0) {
                        int s = m_w - (w - 8);
                        d_x += (m_x - x) * s;
                        d_y += (m_y - y) * s;
                        d_z += (m_z - z) * s;
                    }
                }
            }
            else if (m_w >= 0) {
                int s = m_w - w;
                d_x += (m_x - x) * s;
                d_y += (m_y - y) * s;
                d_z += (m_z - z) * s;
            }
        }

        return new Coord(d_x, d_y, d_z);
    }

    /**
     * @author TechPizza
     * @reason perf
     */
    @Overwrite
    private Vec3 getFlow(LevelSource level, int x, int y, int z) {
        Coord flow = this.ac$getFlowOffset(level, x, y, z);
        Vec3 dir = Vec3.create(flow.x, flow.y, flow.z).normalize();
        if (level.getData(x, y, z) >= 8 && this.isSurroundedByAnySolid(level, x, y, z)) {
            return dir.add(0.0, -6.0, 0.0).normalize();
        }
        return dir;
    }

    @Unique
    private boolean isSurroundedByAnySolid(LevelSource level, int x, int y, int z) {
        return this.isSolid(level, x, y, z - 1, 2) || this.isSolid(level, x, y, z + 1, 3) ||
            this.isSolid(level, x - 1, y, z, 4) || this.isSolid(level, x + 1, y, z, 5) ||
            this.isSolid(level, x, y + 1, z - 1, 2) || this.isSolid(level, x, y + 1, z + 1, 3) ||
            this.isSolid(level, x - 1, y + 1, z, 4) || this.isSolid(level, x + 1, y + 1, z, 5);
    }

    /**
     * @author TechPizza
     * @reason perf
     */
    @Environment(EnvType.CLIENT)
    @Overwrite
    public static double getSlopeAngle(LevelSource level, int x, int y, int z, Material material) {
        if (material == Material.WATER) {
            return getSlopeAngleFrom(Tile.FLOWING_WATER, level, x, y, z);
        }
        else if (material == Material.LAVA) {
            return getSlopeAngleFrom(Tile.FLOWING_LAVA, level, x, y, z);
        }
        return -1000.0;
    }

    @Unique
    private static double getSlopeAngleFrom(Tile tile, LevelSource level, int x, int y, int z) {
        Coord offset = ((ExLiquidTile) tile).ac$getFlowOffset(level, x, y, z);
        if (offset.x == 0 && offset.z == 0) {
            return -1000.0;
        }
        return Math.atan2(offset.z, offset.x) - (Math.PI / 2);
    }
}
