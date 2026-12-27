package dev.adventurecraft.awakening.tile.entity;

import dev.adventurecraft.awakening.common.AC_DebugMode;
import dev.adventurecraft.awakening.entity.AC_EntityLivingScript;
import dev.adventurecraft.awakening.extension.block.ExBlock;
import dev.adventurecraft.awakening.world.BlockPos;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.tileentity.TileEntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.tile.Tile;
import net.minecraft.world.level.tile.entity.TileEntity;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;

import java.util.HashMap;
import java.util.Map;

public class AC_TileEntityMobSpawnerRenderer extends TileEntityRenderer {
    Vec3[] lineColors = {
        Vec3.create(0.00,0.25,0.70),
        Vec3.create(0.10,0.30,0.77),
        Vec3.create(0.20,0.35,0.84),
        Vec3.create(0.30,0.40,0.90),
        Vec3.create(0.85,0.20,0.60),
        Vec3.create(0.86,0.30,0.63),
        Vec3.create(0.87,0.40,0.66),
        Vec3.create(0.88,0.50,0.70)
    };

    private record MobKey(String entityID, int spawnID, int spawnMeta) {
    }

    /** Mobs to draw, with null for what can't be made. They are never added to the level. */
    private final Map<MobKey, Entity> mobs = new HashMap<>();

    @Override
    public void setLevel(Level level) {
        this.mobs.clear();
    }

    public void render(AC_TileEntityMobSpawner entity, double x, double y, double z, float tickTime) {
        if (!AC_DebugMode.active) {
            return;
        }
        if (!entity.showDebugInfo) {
            return;
        }
        this.renderMob(entity, x, y, z, tickTime);
        this.renderBounds(entity, x, y, z);
    }

    private Entity getMob(AC_TileEntityMobSpawner spawner) {
        var key = new MobKey(spawner.entityID, spawner.spawnID, spawner.spawnMeta);
        if (this.mobs.containsKey(key)) {
            return this.mobs.get(key);
        }

        Entity mob = spawner.createEntity();
        if (mob instanceof AC_EntityLivingScript scripted) {
            scripted.setEntityDescription(spawner.entityID.replace(" (Scripted)", ""));
        }
        else if (mob instanceof PrimedTnt tnt) {
            // A moment when it is neither flashing nor growing.
            tnt.life = 75;
        }
        this.mobs.put(key, mob);
        return mob;
    }

    /** Like the vanilla spawner, but shrinks big mobs to fit and draws no shadow. */
    private void renderMob(AC_TileEntityMobSpawner spawner, double x, double y, double z, float tickTime) {
        Entity mob = this.getMob(spawner);
        if (mob == null) {
            return;
        }
        // Its light comes from where it is.
        AC_TileEntityMobSpawner.moveWithRiders(mob, spawner.x + 0.5, spawner.y, spawner.z + 0.5, 0.0F);

        float size = 2.0F;
        for (Entity entity = mob; entity != null; entity = entity.rider) {
            float top = (float) (entity.bb.y0 - mob.bb.y0) + entity.bbHeight;
            size = Math.max(size, Math.max(entity.bbWidth, top));
        }
        float scale = 0.4375F * 2.0F / size;
        double spin = spawner.oSpin + (spawner.spin - spawner.oSpin) * tickTime;
        GL11.glPushMatrix();
        GL11.glTranslatef((float) x + 0.5F, (float) y + 0.4F, (float) z + 0.5F);
        GL11.glRotatef((float) (spin * 10.0 % 360.0), 0.0F, 1.0F, 0.0F);
        GL11.glRotatef(-30.0F, 1.0F, 0.0F, 0.0F);
        GL11.glTranslatef(0.0F, -0.4F, 0.0F);
        GL11.glScalef(scale, scale, scale);
        float light = spawner.level.getBrightness(spawner.x, spawner.y, spawner.z);
        for (Entity entity = mob; entity != null; entity = entity.rider) {
            // A spider's eyes leave the color white.
            GL11.glColor3f(light, light, light);
            EntityRenderDispatcher.INSTANCE.getRenderer(entity).render(entity, 0.0, entity.y - mob.y, 0.0, 0.0F, 1.0F);
        }
        GL11.glPopMatrix();
    }

    private void renderBounds(AC_TileEntityMobSpawner entity, double x, double y, double z) {
        GL11.glPushMatrix();
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glTranslatef((float) x + 0.5F, (float) y + 0.5F, (float) z + 0.5F);
        GL11.glLineWidth(6.0F);
        GL11.glShadeModel(GL11.GL_SMOOTH);
        GL11.glBegin(GL11.GL_LINES);

        for (int i = 0; i < 8; i++) {
            BlockPos min = entity.minVec[i];
            BlockPos max = entity.maxVec[i];
            for (int bX = min.x(); bX <= max.x(); bX++) {
                for (int bY = min.y(); bY <= max.y(); bY++) {
                    for (int bZ = min.z(); bZ <= max.z(); bZ++) {
                        Tile block = Tile.tiles[entity.level.getTile(bX, bY, bZ)];
                        if (block != null && ((ExBlock) block).canBeTriggered()) {
                            GL11.glColor3f(0.0F, 0.0F, 0.0F);
                            GL11.glVertex3f(0.0F, 0.0F, 0.0F);
                            Vec3 c = this.lineColors[i];
                            GL11.glColor3d(c.x, c.y, c.z);
                            GL11.glVertex3f((float) (bX - entity.x), (float) (bY - entity.y), (float) (bZ - entity.z));
                        }
                    }
                }
            }
        }

        GL11.glEnd();
        GL11.glShadeModel(GL11.GL_FLAT);
        GL11.glLineWidth(1.0F);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glPopMatrix();
    }

    public @Override void render(TileEntity entity, double x, double y, double z, float tickTime) {
        this.render((AC_TileEntityMobSpawner) entity, x, y, z, tickTime);
    }
}
