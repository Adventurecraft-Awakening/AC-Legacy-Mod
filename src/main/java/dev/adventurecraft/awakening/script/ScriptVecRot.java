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
    public void saveTo(CompoundTag scope, String name) {
        var data = new CompoundTag();
        data.putDouble("yaw", this.yaw);
        data.putDouble("pitch", this.pitch);
        scope.putTag("VecRot_" + name, data);
    }

    static ScriptVecRot load(CompoundTag data) {
        // The constructor takes floats, but scripts can set doubles.
        var rot = new ScriptVecRot(0, 0);
        rot.yaw = data.getDouble("yaw");
        rot.pitch = data.getDouble("pitch");
        return rot;
    }
}
