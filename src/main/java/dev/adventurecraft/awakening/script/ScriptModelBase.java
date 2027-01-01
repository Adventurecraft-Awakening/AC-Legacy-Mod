package dev.adventurecraft.awakening.script;

import dev.adventurecraft.awakening.extension.client.model.ExCuboid;
import dev.adventurecraft.awakening.extension.client.model.ExTexturedQuad;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.util.MathF;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Polygon;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.level.Level;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.util.vector.Matrix4f;
import org.lwjgl.util.vector.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;

public abstract class ScriptModelBase implements ScriptColor {

    protected final ArrayList<ModelPart> boxes = new ArrayList<>();
    /** For {@link ScriptModelBatch#addFaces}, or null if boxes were added since. */
    private float[] faces;

    public ScriptEntity attachedTo;
    public ScriptModelBase modelAttachment;
    public String texture;

    public double prevX;
    public double prevY;
    public double prevZ;
    public float prevYaw;
    public float prevPitch;
    public float prevRoll;

    // TODO: Vec3 accessors?
    public double x;
    public double y;
    public double z;
    public float yaw;
    public float pitch;
    public float roll;

    public int colorMode = 0;
    private ScriptVec4 color = new ScriptVec4(1.0);
    private int cachedBrightnessKey = -1;

    protected int textureWidth = 64;
    protected int textureHeight = 32;

    protected void transform(float partialTick, Matrix4f matrix) {
        if (this.attachedTo != null) {
            ScriptVec3 position = this.attachedTo.getPosition(partialTick);
            ScriptVecRot rotation = this.attachedTo.getRotation(partialTick);

            matrix.translate((float) position.x, (float) position.y, (float) position.z);
            matrix.rotateY(MathF.toRadians(-rotation.yaw));
            matrix.rotateX(MathF.toRadians(rotation.pitch));
        }
        else if (this.modelAttachment != null) {
            this.modelAttachment.transform(partialTick, matrix);
        }
    }

    /** Applies the position in blocks, and the rotation around it. */
    protected final void moveAndRotate(float partialTick, Matrix4f matrix) {
        float invDelta = 1.0F - partialTick;
        double x = partialTick * this.x + invDelta * this.prevX;
        double y = partialTick * this.y + invDelta * this.prevY;
        double z = partialTick * this.z + invDelta * this.prevZ;
        matrix.translate((float) x, (float) y, (float) z);

        float rad = MathF.toRadians(partialTick);
        float invRad = MathF.toRadians(invDelta);
        matrix.rotateY(rad * this.yaw + invRad * this.prevYaw);
        matrix.rotateX(rad * this.pitch + invRad * this.prevPitch);
        matrix.rotateZ(rad * this.roll + invRad * this.prevRoll);
    }

    protected final void addCuboid(
        float x, float y, float z,
        float sizeX, float sizeY, float sizeZ,
        int textureOffsetX, int textureOffsetY,
        float inflate, boolean mirror) {
        var cuboid = new ModelPart(textureOffsetX, textureOffsetY);
        cuboid.mirror = mirror;
        var exCuboid = (ExCuboid) cuboid;
        exCuboid.setTWidth(this.textureWidth);
        exCuboid.setTHeight(this.textureHeight);
        exCuboid.addBoxInverted(x, y, z, sizeX, sizeY, sizeZ, inflate);
        this.boxes.add(cuboid);
        this.faces = null;
    }

    protected void render(float partialTick, Matrix4f transform, ScriptModelBatch batch) {
        if (boxes.isEmpty()) {
            return;
        }
        Level world = Minecraft.instance.level;

        var localMat = new Matrix4f();
        this.transform(partialTick, localMat);

        switch (this.colorMode) {
            case 1:
                // using the position of the attached entity
                if (this.attachedTo != null && this.attachedTo.entity != null) {
                    this.setBrightness(this.attachedTo.entity.getBrightness(partialTick));
                }
                //if the entity DON'T exist it's like setting it to mode 2
                break;
            case 2:
                // usage for custom RGB Values
                break;
            case 3:
                // use the lightning value of the attached model
                if (this.modelAttachment != null) {
                    this.color.setXyz(this.modelAttachment.color);
                }
                break;
            default:
                // Default lightning values
                var vr = Matrix4f.transform(localMat, 0f, 0f, 0f, new Vector3f());
                int vX = (int) Math.floor(vr.x);
                // Slightly higher, as the zero point of a bone is often at the floor, and turns into it.
                int vY = (int) Math.floor(vr.y + 0.25F);
                int vZ = (int) Math.floor(vr.z);

                int key = ((ExWorld) world).getLightUpdateHash(vX, vY, vZ);
                if (this.cachedBrightnessKey != key) {
                    this.cachedBrightnessKey = key;
                    this.setBrightness(world.getBrightness(vX, vY, vZ));
                }
                break;
        }

        if (this.faces == null) {
            this.faces = this.collectFaces();
        }
        batch.setStyle(this.texture, this.getColor());
        batch.addFaces(this.faces, Matrix4f.mul(transform, localMat, localMat));
    }

    private float[] collectFaces() {
        var result = new float[this.boxes.size() * 6 * ScriptModelBatch.FACE_SIZE];
        int i = 0;
        for (ModelPart cuboid : this.boxes) {
            for (Polygon face : ((ExCuboid) cuboid).getFaces()) {
                for (var vertex : face.vertices) {
                    result[i++] = (float) vertex.pos.x / 16.0F;
                    result[i++] = (float) vertex.pos.y / 16.0F;
                    result[i++] = (float) vertex.pos.z / 16.0F;
                    result[i++] = vertex.u;
                    result[i++] = vertex.v;
                }
                var normal = ExTexturedQuad.getNormal(face);
                result[i++] = (float) normal.x;
                result[i++] = (float) normal.y;
                result[i++] = (float) normal.z;
            }
        }
        return result;
    }

    protected void update() {
        this.prevX = this.x;
        this.prevY = this.y;
        this.prevZ = this.z;

        this.prevRoll = this.roll;
        this.prevPitch = this.pitch;
        this.prevYaw = this.yaw;
    }

    public void removeFromRendering() {
        activeModels.remove(this);
    }

    /** Removes this model, and all that are attached to it or to each other. */
    public void removeAll() {
        for (ScriptModelBase model : activeModels.toArray(new ScriptModelBase[0])) {
            var seen = new HashSet<ScriptModelBase>(); // Scripts can attach models in a circle.
            ScriptModelBase parent = model;
            while (parent != null && parent != this && seen.add(parent)) {
                // As in transform, an entity wins.
                parent = parent.attachedTo == null ? parent.modelAttachment : null;
            }
            if (parent == this) {
                model.removeFromRendering();
            }
        }
    }

    public void addToRendering() {
        activeModels.add(this);
    }

    public void setBrightness(float brightness) {
        this.setRGB(brightness, brightness, brightness);
    }

    @Deprecated
    public void setRGB(double r, double g, double b) {
        this.color.setR(r);
        this.color.setG(g);
        this.color.setB(b);
    }

    @Deprecated
    public void setRGBA(double r, double g, double b, double a) {
        this.color.setR(r);
        this.color.setG(g);
        this.color.setB(b);
        this.color.setA(a);
    }

    public void setPosition(double x, double y, double z) {
        this.moveTo(x, y, z);
        this.prevX = this.x;
        this.prevY = this.y;
        this.prevZ = this.z;
    }

    public void setPosition(ScriptVec3 vec) {
        this.setPosition(vec.x, vec.y, vec.z);
    }

    public ScriptVec3 getPosition() {
        return new ScriptVec3(x, y, z);
    }

    public void moveTo(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public void moveBy(double x, double y, double z) {
        float yaw = MathF.toRadians(this.yaw);
        float pitch = MathF.toRadians(this.pitch);
        float roll = MathF.toRadians(this.roll);

        float sinYaw = MathF.sin(yaw);
        float cosYaw = MathF.cos(yaw);
        double tmp = x * cosYaw + z * sinYaw;
        z = z * cosYaw - x * sinYaw;
        x = tmp;

        float sinPitch = MathF.sin(pitch);
        float cosPitch = MathF.cos(pitch);
        tmp = z * cosPitch + y * sinPitch;
        y = y * cosPitch - z * sinPitch;
        z = tmp;

        float sinRoll = MathF.sin(roll);
        float cosRoll = MathF.cos(roll);
        tmp = y * cosRoll + x * sinRoll;
        x = x * cosRoll - y * sinRoll;

        x += this.x;
        tmp += this.y;
        z += this.z;
        this.moveTo(x, tmp, z);
    }

    public void rotateTo(float yaw, float pitch, float roll) {
        this.yaw = yaw;
        this.pitch = pitch;
        this.roll = roll;
    }

    public void rotateBy(float yaw, float pitch, float roll) {
        yaw += this.yaw;
        pitch += this.pitch;
        roll += this.roll;
        this.rotateTo(yaw, pitch, roll);
    }

    public void setRotation(float yaw, float pitch, float roll) {
        this.rotateTo(yaw, pitch, roll);
        this.prevYaw = this.yaw;
        this.prevPitch = this.pitch;
        this.prevRoll = this.roll;
    }

    public void setRotation(ScriptVec3 vec) {
        this.setRotation((float) vec.x, (float) vec.y, (float) vec.z);
    }

    public ScriptVec3 getRotation() {
        return new ScriptVec3(this.yaw, this.pitch, this.roll);
    }

    @Override
    public ScriptVec4 getColor() {
        return this.color;
    }

    @Override
    public void setColor(ScriptVec4 value) {
        if (value == null) {
            value = new ScriptVec4(1.0F);
        }
        this.color = value;
    }

    @Deprecated
    public double getColorRed() {
        return this.color.getR();
    }

    @Deprecated
    public void setColorRed(double value) {
        this.color.setR(value);
    }

    @Deprecated
    public double getColorGreen() {
        return this.color.getG();
    }

    @Deprecated
    public void setColorGreen(double value) {
        this.color.setG(value);
    }

    @Deprecated
    public double getColorBlue() {
        return this.color.getB();
    }

    @Deprecated
    public void setColorBlue(double value) {
        this.color.setB(value);
    }

    @Deprecated
    public double getColorAlpha() {
        return this.color.getA();
    }

    @Deprecated
    public void setColorAlpha(double value) {
        this.color.setA(value);
    }

    @Deprecated
    public int getModes() {
        return this.colorMode;
    }

    @Deprecated
    public void setModes(int value) {
        this.colorMode = value;
    }

    protected static final ArrayList<ScriptModelBase> activeModels = new ArrayList<>();

    public static void renderAll(float partialTick, Matrix4f transform) {
        GL11.glEnable(GL12.GL_RESCALE_NORMAL);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_ALPHA_TEST);

        // The corners are moved on the CPU, so that many models fit into one draw.
        GL11.glLoadIdentity();
        var batch = new ScriptModelBatch();
        for (ScriptModelBase scriptModel : activeModels) {
            scriptModel.render(partialTick, transform, batch);
        }
        batch.end();

        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL12.GL_RESCALE_NORMAL);
    }

    public static void updateAll() {
        for (ScriptModelBase scriptModel : activeModels) {
            scriptModel.update();
        }
    }

    public static void clearAll() {
        activeModels.clear();
    }
}
