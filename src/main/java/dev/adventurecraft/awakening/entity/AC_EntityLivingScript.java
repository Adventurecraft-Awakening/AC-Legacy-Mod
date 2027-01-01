package dev.adventurecraft.awakening.entity;

import dev.adventurecraft.awakening.common.IEntityPather;
import dev.adventurecraft.awakening.extension.entity.ExMob;
import dev.adventurecraft.awakening.extension.entity.ai.pathing.ExEntityPath;
import dev.adventurecraft.awakening.extension.nbt.ExCompoundTag;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.extension.world.ExWorldProperties;
import dev.adventurecraft.awakening.script.EntityDescriptions;
import dev.adventurecraft.awakening.script.ScopeTag;
import dev.adventurecraft.awakening.script.ScriptEntity;
import dev.adventurecraft.awakening.script.ScriptEntityDescription;
import dev.adventurecraft.awakening.tile.entity.AC_TileEntityNpcPath;
import dev.adventurecraft.awakening.util.MathF;
import dev.adventurecraft.awakening.world.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;

import java.util.Objects;

public class AC_EntityLivingScript extends Mob implements IEntityPather {

    private static final int PATH_RETRY_TICKS = 5;

    private String initDescTo;
    private String descriptionName;
    private float prevWidth = 0.6F;
    private float prevHeight = 1.8F;
    private Scriptable scope;
    private String onCreated = "";
    private String onUpdate = "";
    private String onPathReached = "";
    private String onAttacked = "";
    private String onDeath = "";
    private String onInteraction = "";
    private Path path;
    private Entity pathToEntity;
    private final BlockPos.Mut pathToVec = BlockPos.mutZero();
    private boolean hasPathToVec;
    /** Where the last path to the current target ended, or null. */
    private BlockPos reachedPos;
    private float maxPathDistance = 64.0F;
    private int nextPathIn;
    /** Ticks until the next search after one that found no path. Such a search is slow, as it goes everywhere. */
    private int retryPathIn;
    private double prevDistToPoint = Double.POSITIVE_INFINITY;
    private AC_TileEntityNpcPath triggerOnPath = null;
    private boolean ranOnCreated = false;

    public AC_EntityLivingScript(Level world) {
        super(world);
        this.scope = ((ExWorld) world).getScript().getNewScope();
        Object jsEntity = Context.javaToJS(ScriptEntity.getEntityClass(this), this.scope);
        ScriptableObject.putProperty(this.scope, "entity", jsEntity);
    }

    /** The created script of the description runs on the next tick, unless {@link #runCreatedScript} is called before. */
    public void setEntityDescription(String name) {
        this.setEntityDescription(name, true);
    }

    private void setEntityDescription(String name, boolean reset) {
        this.descriptionName = name;
        ScriptEntityDescription desc = EntityDescriptions.getDescription(name);
        if (desc == null) {
            return;
        }

        if (reset) {
            this.health = desc.health;
            ((ExMob) this).setMaxHealth(desc.health);
            this.setOnCreated(desc.onCreated);
            this.setOnUpdate(desc.onUpdate);
            this.setOnPathReached(desc.onPathReached);
            this.setOnAttacked(desc.onAttacked);
            this.setOnDeath(desc.onDeath);
            this.setOnInteraction(desc.onInteraction);
        }

        this.bbWidth = desc.width;
        this.bbHeight = desc.height;
        if (((ExWorldProperties) this.level.levelData).getEntityDescriptionHitbox()) {
            // Rebuilds the bounding box, which otherwise keeps the default size.
            this.setPos(this.x, this.y, this.z);
        }
        this.textureName = desc.texture;
        this.runSpeed = desc.moveSpeed;
    }

    @Override
    protected void serverAiStep() {
    }

    @Override
    public void tick() {
        if (this.initDescTo != null) {
            if (!this.initDescTo.isEmpty()) {
                this.setEntityDescription(this.initDescTo, false);
            }
            this.initDescTo = null;
        }

        if (!this.ranOnCreated) {
            this.runCreatedScript();
        }

        this.prevWidth = this.bbWidth;
        this.prevHeight = this.bbHeight;
        this.continuePathing();
        this.runUpdateScript();
        super.tick();
    }

    @Override
    public boolean hurt(Entity entity, int damage) {
        Object jsEntity = Context.javaToJS(ScriptEntity.getEntityClass(entity), this.scope);
        ScriptableObject.putProperty(this.scope, "attackingEntity", jsEntity);
        ScriptableObject.putProperty(this.scope, "attackingDamage", damage);
        return this.runOnAttackedScript() && super.hurt(entity, damage);
    }

    @Override
    public void remove() {
        super.remove();
        this.runDeathScript();
    }

    @Override
    public boolean interact(Player entity) {
        return this.runOnInteractionScript();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        var exTag = (ExCompoundTag) tag;
        exTag.putNonEmptyString("descriptionName", this.descriptionName);
        exTag.putNonEmptyString("onCreated", this.getOnCreated());
        exTag.putNonEmptyString("onUpdate", this.getOnUpdate());
        exTag.putNonEmptyString("onPathReached", this.getOnPathReached());
        exTag.putNonEmptyString("onAttacked", this.getOnAttacked());
        exTag.putNonEmptyString("onDeath", this.getOnDeath());
        exTag.putNonEmptyString("onInteraction", this.getOnInteraction());

        tag.putTag("scope", ((ExWorld) this.level).getScript().scopeTag.getTagFromScope(this.scope));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.initDescTo = tag.getString("descriptionName");
        this.setOnCreated(tag.getString("onCreated"));
        this.setOnUpdate(tag.getString("onUpdate"));
        this.setOnPathReached(tag.getString("onPathReached"));
        this.setOnAttacked(tag.getString("onAttacked"));
        this.setOnDeath(tag.getString("onDeath"));
        this.setOnInteraction(tag.getString("onInteraction"));

        ((ExCompoundTag) tag).findCompound("scope").ifPresent(c -> ScopeTag.loadScopeFromTag(this.scope, c));
    }

    private Object runScript(String name) {
        if (name.isEmpty()) {
            return null;
        }
        return ((ExWorld) this.level).getScriptHandler().runScript(name, this.scope);
    }

    public void runCreatedScript() {
        this.runScript(this.getOnCreated());
        this.ranOnCreated = true;
    }

    private void runUpdateScript() {
        this.runScript(this.getOnUpdate());
    }

    private void runPathCompletedScript() {
        this.runScript(this.getOnPathReached());
    }

    private boolean runOnAttackedScript() {
        Object result = this.runScript(this.getOnAttacked());
        return result instanceof Boolean b ? b : true;
    }

    private void runDeathScript() {
        this.runScript(this.getOnDeath());
    }

    private boolean runOnInteractionScript() {
        Object result = this.runScript(this.getOnInteraction());
        return result instanceof Boolean b ? b : true;
    }

    public boolean isPathing() {
        return this.pathToEntity != null || this.hasPathToVec || this.path != null;
    }

    public void pathToEntity(Entity entity) {
        this.pathToEntity = entity;
        this.hasPathToVec = false;
        this.reachedPos = null;
        this.path = this.level.findPath(this, this.pathToEntity, this.maxPathDistance);
        this.retryPathIn = this.path == null ? PATH_RETRY_TICKS : 0;
        this.nextPathIn = this.level.random.nextInt(40) + 60;
        this.prevDistToPoint = Double.POSITIVE_INFINITY;
        this.setTriggerOnPath(null);
    }

    public void pathToPosition(int x, int y, int z) {
        this.pathToEntity = null;
        this.pathToVec.set(x, y, z);
        this.hasPathToVec = true;
        this.reachedPos = null;
        this.path = this.level.findPath(this, x, y, z, this.maxPathDistance);
        this.retryPathIn = this.path == null ? PATH_RETRY_TICKS : 0;
        this.nextPathIn = this.level.random.nextInt(40) + 60;
        this.prevDistToPoint = Double.POSITIVE_INFINITY;
        this.setTriggerOnPath(null);
    }

    public void clearPathing() {
        this.pathToEntity = null;
        this.hasPathToVec = false;
        this.path = null;
        this.setTriggerOnPath(null);
        this.zza = 0.0F;
    }

    private void continuePathing() {
        if (!this.isPathing()) {
            return;
        }
        if (this.path == null && --this.retryPathIn > 0) {
            return;
        }

        if (this.path == null || --this.nextPathIn <= 0 && this.pathToEntity != null &&
            ((ExEntityPath) this.path).needNewPath(this.pathToEntity)) {
            if (this.pathToEntity != null) {
                this.path = this.level.findPath(this, this.pathToEntity, this.maxPathDistance);
            }
            else {
                var p = this.pathToVec;
                this.path = this.level.findPath(this, p.x(), p.y(), p.z(), this.maxPathDistance);
            }

            this.retryPathIn = this.path == null ? PATH_RETRY_TICKS : 0;
            this.nextPathIn = this.level.random.nextInt(40) + 10;
            this.prevDistToPoint = Double.POSITIVE_INFINITY;
        }

        if (this.path == null) {
            return;
        }

        Vec3 point = this.path.current(this);
        this.zza = 0.0F;
        this.jumping = false;
        double dist = point.distanceToSqr(this.x, point.y, this.z);
        if (dist >= this.prevDistToPoint && this.nextPathIn > 5) {
            this.nextPathIn = this.level.random.nextInt(5) + 1;
        }

        this.prevDistToPoint = dist;

        double maxDist = (double) this.bbWidth * 1.1D;
        maxDist *= maxDist;

        while (point != null && point.distanceToSqr(this.x, point.y, this.z) < maxDist) {
            this.path.next();
            if (this.path.isDone()) {
                this.path = null;
                this.onPathEnd(BlockPos.floor(point));
                return;
            }
            point = this.path.current(this);
            this.prevDistToPoint = Double.POSITIVE_INFINITY;
        }

        if (point != null) {
            double dX = point.x - this.x;
            double dZ = point.z - this.z;
            double dY = point.y - Math.floor(this.bb.y0 + 0.5D);
            float newYaw = (float) MathF.toDegrees(Math.atan2(dZ, dX)) - 90.0F;
            float extraYaw = MathF.clampAngle(newYaw - this.yRot, -30.0F, 30.0F);

            this.zza = this.runSpeed;
            this.yRot += extraYaw;
            if (dY > 0.0D) {
                this.jumping = true;
            }
        }
    }

    private void onPathEnd(BlockPos pos) {
        // The entity keeps its target, so that it stays there, and moves on once a blocked way opens.
        // That finds a path which ends at once, every tick.
        boolean again = this.reachedPos != null && pos.equals(this.reachedPos);
        this.reachedPos = pos;
        if (again && !((ExWorldProperties) this.level.levelData).getRepeatPathReached()) {
            return;
        }

        this.runPathCompletedScript();
        var path = this.getTriggerOnPath();
        if (path != null) {
            path.pathFinished();
        }
    }

    @Override
    public Path getCurrentPath() {
        return this.path;
    }

    public AC_TileEntityNpcPath getTriggerOnPath() {
        return this.triggerOnPath;
    }

    public void setTriggerOnPath(AC_TileEntityNpcPath path) {
        this.triggerOnPath = path;
    }

    public float getPrevWidth() {
        return prevWidth;
    }

    public float getPrevHeight() {
        return prevHeight;
    }

    // Scripts can pass null to the setters below, which is the same as no script.

    public String getOnInteraction() {
        return onInteraction;
    }

    public void setOnInteraction(String onInteraction) {
        this.onInteraction = Objects.requireNonNullElse(onInteraction, "");
    }

    public String getOnDeath() {
        return onDeath;
    }

    public void setOnDeath(String onDeath) {
        this.onDeath = Objects.requireNonNullElse(onDeath, "");
    }

    public String getOnAttacked() {
        return onAttacked;
    }

    public void setOnAttacked(String onAttacked) {
        this.onAttacked = Objects.requireNonNullElse(onAttacked, "");
    }

    public String getOnPathReached() {
        return onPathReached;
    }

    public void setOnPathReached(String onPathReached) {
        this.onPathReached = Objects.requireNonNullElse(onPathReached, "");
    }

    public String getOnUpdate() {
        return onUpdate;
    }

    public void setOnUpdate(String onUpdate) {
        this.onUpdate = Objects.requireNonNullElse(onUpdate, "");
    }

    public String getOnCreated() {
        return onCreated;
    }

    public void setOnCreated(String onCreated) {
        this.onCreated = Objects.requireNonNullElse(onCreated, "");
        this.ranOnCreated = false;
    }
}
