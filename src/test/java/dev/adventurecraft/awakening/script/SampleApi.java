package dev.adventurecraft.awakening.script;

/** Stands for the script API in tests. It is in this package because scripts can only use classes from here. */
public class SampleApi {

    public int calls;
    public int width = 5;

    public ScriptEntity getPlayer() {
        return new ScriptEntity();
    }

    public ScriptEntity spawn(String type, double x) {
        this.calls++;
        return new ScriptEntity();
    }

    public ScriptEntity spawn(String type) {
        this.calls++;
        return new ScriptEntity();
    }

    public ScriptEntity[] findAll(double var1) {
        this.calls++;
        return new ScriptEntity[0];
    }

    public int getBlockID(int x, int y, int z) {
        this.calls++;
        return 1;
    }

    public void setBlockID(int x, int y, int z, int id) {
        this.calls++;
    }

    /** There is no getter, so this can only be written. */
    public void setTitle(String title) {
        this.calls++;
    }

    public Object[] getHits() {
        return new Object[] {1.5, "a", null};
    }

    public ScriptEntity getTarget() {
        return null;
    }

    public float getPace() {
        return 0.12345678f;
    }

    public java.io.File getFile() {
        return null;
    }

    public int getBroken() {
        throw new IllegalStateException("broken");
    }

    public static class ScriptEntity {

        public int getHealth() {
            return 20;
        }

        public void setHealth(int value) {
            throw new AssertionError("set");
        }

        public String getName() {
            return "Bob";
        }

        public ScriptVec3 getPosition() {
            return new ScriptVec3(1, 2, 3);
        }
    }
}
