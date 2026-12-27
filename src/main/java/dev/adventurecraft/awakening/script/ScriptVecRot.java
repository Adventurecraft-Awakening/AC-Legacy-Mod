package dev.adventurecraft.awakening.script;

import net.minecraft.nbt.CompoundTag;
import dev.adventurecraft.awakening.util.FacingUtil;

public class ScriptVecRot implements ScopePersistent {

    public double yaw;
    public double pitch;

    public ScriptVecRot(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = pitch;
    }

    public int getFacing() {
        return FacingUtil.getFacing(this.yaw);
    }

    @Override
    public void save(CompoundTag scope, String name) {
        var data = new CompoundTag();
        data.putDouble("yaw", this.yaw);
        data.putDouble("pitch", this.pitch);
        scope.putTag("VecRot_" + name, data);
    }

    @Override
    public void load(CompoundTag data) {
        this.yaw = data.getDouble("yaw");
        this.pitch = data.getDouble("pitch");
    }
}
