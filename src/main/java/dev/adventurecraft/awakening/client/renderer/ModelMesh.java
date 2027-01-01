package dev.adventurecraft.awakening.client.renderer;

import dev.adventurecraft.awakening.client.gl.*;
import dev.adventurecraft.awakening.client.rendering.MemoryTesselator;
import dev.adventurecraft.awakening.extension.client.model.ExTexturedQuad;
import dev.adventurecraft.awakening.util.GLUtil;
import net.minecraft.client.model.Polygon;
import net.minecraft.client.model.Vertex;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;

/** The faces of a part of a model, in a buffer on the GPU. */
public final class ModelMesh {

    private final GLBuffer vertexBuffer;
    private final int quadCount;

    public ModelMesh(GLDevice device, Polygon[] faces, float scale) {
        try (var stack = MemoryStack.stackPush()) {
            // In the format of MemoryTesselator.
            ByteBuffer data = stack.malloc(faces.length * 4 * MemoryTesselator.BYTE_STRIDE);
            for (Polygon face : faces) {
                var normal = ExTexturedQuad.getNormal(face);
                int packedNormal = GLUtil.packByteNormal((float) normal.x, (float) normal.y, (float) normal.z);
                for (Vertex vertex : face.vertices) {
                    data.putFloat((float) vertex.pos.x * scale);
                    data.putFloat((float) vertex.pos.y * scale);
                    data.putFloat((float) vertex.pos.z * scale);
                    data.putFloat(vertex.u).putFloat(vertex.v);
                    data.putInt(0xFFFFFFFF); // White. draw uses the current color instead.
                    data.putInt(packedNormal);
                }
            }
            data.flip();

            this.quadCount = faces.length;
            this.vertexBuffer = device.newBuffer(data.remaining());
            device.bind(GLBufferTarget.ARRAY_BUFFER, this.vertexBuffer);
            device.alloc(GLBufferTarget.ARRAY_BUFFER, this.vertexBuffer.sizeInBytes(), GLBufferUsage.STATIC_DRAW);
            device.uploadData(GLBufferTarget.ARRAY_BUFFER, 0, data);
            device.unbind(GLBufferTarget.ARRAY_BUFFER);
        }
    }

    /** Draws it in the current color. */
    public void draw(GLDevice device) {
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glEnableClientState(GL11.GL_NORMAL_ARRAY);

        device.bind(GLBufferTarget.ARRAY_BUFFER, this.vertexBuffer);
        device.bindQuadElements(GLBufferTarget.ELEMENT_BUFFER, GLElementType.SHORT, this.quadCount);

        int stride = MemoryTesselator.BYTE_STRIDE;
        GL11.glVertexPointer(3, GL11.GL_FLOAT, stride, 0L);
        GL11.glTexCoordPointer(2, GL11.GL_FLOAT, stride, 12L);
        GL11.glNormalPointer(GL11.GL_BYTE, stride, 24L);
        GL11.glDrawElements(GL11.GL_TRIANGLES, this.quadCount * 6, GLElementType.SHORT.symbol, 0);

        device.unbind(GLBufferTarget.ARRAY_BUFFER);
        device.unbind(GLBufferTarget.ELEMENT_BUFFER);

        GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glDisableClientState(GL11.GL_NORMAL_ARRAY);
    }
}
