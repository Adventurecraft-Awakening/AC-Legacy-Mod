package dev.adventurecraft.awakening.entity;

import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.extension.client.gui.ExInGameHud;
import dev.adventurecraft.awakening.extension.nbt.ExCompoundTag;
import dev.adventurecraft.awakening.util.MathF;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public class AC_EntityNPC extends AC_EntityLivingScript {

    public String npcName;
    public String chatMsg;
    /** Whether the spawn position is set, by the first tick or from a save. */
    boolean initialSpot = false;
    public double spawnX;
    public double spawnY;
    public double spawnZ;
    public boolean pathToHome = true;
    public boolean trackPlayer = true;
    public boolean isAttackable = false;
    public Entity entityToTrack = null;

    public AC_EntityNPC(Level world) {
        super(world);
        this.textureName = "/mob/char.png";
        this.npcName = "New NPC";
        this.chatMsg = "Hello!";
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    public void tick() {
        if (this.initialSpot && this.pathToHome && !this.isPathing() &&
            this.distanceToSqr(this.spawnX, this.spawnY, this.spawnZ) > 4.0D) {
            this.pathToPosition((int) this.spawnX, (int) this.spawnY, (int) this.spawnZ);
        }

        super.tick();
        if (this.trackPlayer && this.entityToTrack == null) {
            this.entityToTrack = this.findPlayerToTrack();
        }

        if (this.entityToTrack != null) {
            if (!this.entityToTrack.isAlive()) {
                this.entityToTrack = null;
            }
            else if (this.entityToTrack.distanceTo(this) > 16.0F || !this.canSee(this.entityToTrack)) {
                this.entityToTrack = null;
            }
        }

        if (this.entityToTrack != null) {
            double dX = this.entityToTrack.x - this.x;
            double dZ = this.entityToTrack.z - this.z;
            float newYaw = (float) Math.toDegrees(Math.atan2(dZ, dX)) - 90.0F;

            float extraYaw = MathF.clampAngle(newYaw - this.yRot, -10.0F, 10.0F);
            this.yRot += extraYaw;
        }

    }

    @Override
    protected void serverAiStep() {
        if (this.initialSpot) {
            return;
        }
        this.initialSpot = true;
        this.spawnX = this.x;
        this.spawnY = this.y;
        this.spawnZ = this.z;
    }

    protected Entity findPlayerToTrack() {
        Player var1 = this.level.getNearestPlayer(this, 16.0D);
        return var1 != null && this.canSee(var1) ? var1 : null;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void push(Entity entity) {
        //System.out.println("collision"); TODO ???
    }

    public boolean seesThePlayer() {
        return this.entityToTrack != null;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("npcName", this.npcName);
        tag.putString("chatMsg", this.chatMsg);
        tag.putString("texture", this.textureName);
        if (this.initialSpot) {
            tag.putDouble("spawnX", this.spawnX);
            tag.putDouble("spawnY", this.spawnY);
            tag.putDouble("spawnZ", this.spawnZ);
        }
        tag.putBoolean("pathToHome", this.pathToHome);
        tag.putBoolean("trackPlayer", this.trackPlayer);
        tag.putBoolean("isAttackable", this.isAttackable);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        var exTag = (ExCompoundTag) tag;

        this.npcName = tag.getString("npcName");
        this.chatMsg = tag.getString("chatMsg");
        this.textureName = tag.getString("texture");

        if (tag.hasKey("spawnX")) {
            this.spawnX = tag.getDouble("spawnX");
            this.spawnY = tag.getDouble("spawnY");
            this.spawnZ = tag.getDouble("spawnZ");
            this.initialSpot = true;
        }

        exTag.findBool("pathToHome").ifPresent(b -> this.pathToHome = b);
        exTag.findBool("trackPlayer").ifPresent(b -> this.trackPlayer = b);
        exTag.findBool("isAttackable").ifPresent(b -> this.isAttackable = b);
    }

    @Override
    public boolean interact(Player entity) {
        if (super.interact(entity)) {
            if (this.chatMsg != null && !this.chatMsg.isEmpty()) {
                ((ExInGameHud) Minecraft.instance.gui).addMessage(Node.text(String.format("<%s> %s", this.npcName, this.chatMsg)));
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean hurt(Entity entity, int damage) {
        return this.isAttackable && super.hurt(entity, damage);
    }
}
