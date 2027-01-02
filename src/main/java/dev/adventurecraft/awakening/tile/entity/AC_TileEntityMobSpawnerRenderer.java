package dev.adventurecraft.awakening.tile.entity;

import dev.adventurecraft.awakening.common.AC_DebugMode;
import dev.adventurecraft.awakening.entity.AC_EntityLivingScript;
import dev.adventurecraft.awakening.extension.block.ExBlock;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.util.GLUtil;
import dev.adventurecraft.awakening.world.BlockPos;
import net.minecraft.client.Lighting;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.tileentity.TileEntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Squid;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.tile.Tile;
import net.minecraft.world.level.tile.entity.TileEntity;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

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

    /** Like the vanilla spawner, but shrinks big mobs to fit, keeps them in the middle and draws no shadow. */
    private void renderMob(AC_TileEntityMobSpawner spawner, double x, double y, double z, float tickTime) {
        Entity mob = this.getMob(spawner);
        if (mob == null) {
            return;
        }
        float scale = 0.8F / placeMob(spawner, mob, 2.0F);
        double spin = spawner.oSpin + (spawner.spin - spawner.oSpin) * tickTime;
        GL11.glPushMatrix();
        GL11.glTranslatef((float) x + 0.5F, (float) y + 0.5F, (float) z + 0.5F);
        GL11.glRotatef((float) (spin * 10.0 % 360.0), 0.0F, 1.0F, 0.0F);
        GL11.glRotatef(-30.0F, 1.0F, 0.0F, 0.0F);
        GL11.glScalef(scale, scale, scale);
        GL11.glTranslatef(0.0F, getHeight(mob) / -2.0F, 0.0F);
        drawMob(mob, spawner.level.getBrightness(spawner.x, spawner.y, spawner.z));
        GL11.glPopMatrix();
    }

    /** Draws the mob of a spawner into a box of a menu, like the player in the inventory. */
    public void renderMobInMenu(AC_TileEntityMobSpawner spawner, IntRect box, float tickTime) {
        Entity mob = this.getMob(spawner);
        if (mob == null) {
            return;
        }
        float scale = Math.min(box.w, box.h) * 0.65F / placeMob(spawner, mob, 1.0F);
        double spin = spawner.oSpin + (spawner.spin - spawner.oSpin) * tickTime;

        IntRect clip = GLUtil.projectModelViewProj(box.asFloat()).round().asInt();
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(clip.x, clip.y, clip.w, clip.h);

        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL12.GL_RESCALE_NORMAL);
        GL11.glEnable(GL11.GL_COLOR_MATERIAL);
        GL11.glPushMatrix();
        GL11.glTranslatef(box.x + box.w / 2.0F, box.bot() - box.h * 0.2F, 200.0F);
        GL11.glScalef(-scale, scale, scale);
        GL11.glRotatef(180.0F, 0.0F, 0.0F, 1.0F);
        // One light comes from the front, on the side that the face is turned to, and the other from above.
        GL11.glPushMatrix();
        GL11.glRotatef(45.0F, 1.0F, 0.0F, 0.0F);
        GL11.glRotatef(55.0F, 0.0F, 1.0F, 0.0F);
        Lighting.turnOn();
        GL11.glPopMatrix();
        // From above, and turned to the side while it doesn't spin.
        GL11.glRotatef(20.0F, 1.0F, 0.0F, 0.0F);
        GL11.glRotatef((float) (30.0 + spin * 10.0 % 360.0), 0.0F, 1.0F, 0.0F);
        EntityRenderDispatcher.INSTANCE.playerRotY = 180.0F;
        drawMob(mob, 1.0F);
        GL11.glPopMatrix();
        Lighting.turnOff();
        GL11.glDisable(GL12.GL_RESCALE_NORMAL);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glDisable(GL11.GL_DEPTH_TEST); // The rest of the menu goes on top.
    }

    /** Moves the mob into the spawner, as its light comes from where it is. Returns its size. */
    private static float placeMob(AC_TileEntityMobSpawner spawner, Entity mob, float minSize) {
        AC_TileEntityMobSpawner.moveWithRiders(mob, spawner.x + 0.5, spawner.y, spawner.z + 0.5, 0.0F);

        if (mob instanceof Ghast) {
            return 7.5F; // Bigger than its hitbox.
        }
        float size = Math.max(minSize, getHeight(mob));
        for (Entity entity = mob; entity != null; entity = entity.rider) {
            size = Math.max(size, entity.bbWidth);
        }
        return size;
    }

    /** The height of the mob with its riders. Half of it is the middle of what {@link #drawMob} draws. */
    private static float getHeight(Entity mob) {
        // Models are roughly as tall as the hitbox, except for these.
        if (mob instanceof Squid) {
            return 2.0F;
        }
        if (mob instanceof Ghast) {
            return 5.5F; // Less than its size, as its tentacles reach below its feet.
        }
        float height = 0.0F;
        for (Entity entity = mob; entity != null; entity = entity.rider) {
            height = Math.max(height, (float) (entity.bb.y0 - mob.bb.y0) + entity.bbHeight);
        }
        return height;
    }

    /** Draws the mob and its riders, standing on the origin. */
    private static void drawMob(Entity mob, float light) {
        // The position of carts and blocks is in the middle of their hitbox.
        double bottom = mob.bb.y0;
        if (mob instanceof Squid) {
            bottom -= 1.25; // Its tentacles hang down.
        }
        for (Entity entity = mob; entity != null; entity = entity.rider) {
            // A spider's eyes leave the color white.
            GL11.glColor3f(light, light, light);
            EntityRenderDispatcher.INSTANCE.getRenderer(entity).render(entity, 0.0, entity.y - bottom, 0.0, 0.0F, 1.0F);
        }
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
