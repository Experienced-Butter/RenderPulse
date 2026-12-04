package com.renderpulse.client.instancing;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;

import java.nio.FloatBuffer;
import java.util.List;

/**
 * Holds GPU-resident static geometry (VBO + VAO) captured from a single BlockEntityRenderer call.
 */
public final class CapturedMesh {

    public static final int FLOATS_PER_VERTEX = 12;
    public static final int STRIDE_BYTES = FLOATS_PER_VERTEX * Float.BYTES;

    public static final class SubMesh {
        public final ResourceLocation texture;
        public final int vao;
        public final int vbo;
        public final int vertexCount;

        public SubMesh(ResourceLocation texture, float[] vertexData, int vertexCount) {
            this.texture = texture;
            this.vertexCount = vertexCount;
            this.vao = GlStateManager._glGenVertexArrays();
            this.vbo = GlStateManager._glGenBuffers();

            BufferUploader.reset();
            GlStateManager._glBindVertexArray(this.vao);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, this.vbo);
            FloatBuffer buf = BufferUtils.createFloatBuffer(vertexData.length);
            buf.put(vertexData).flip();
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, buf, GL15.GL_STATIC_DRAW);

            GL20.glEnableVertexAttribArray(0);
            GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, STRIDE_BYTES, 0);
            GL20.glEnableVertexAttribArray(1);
            GL20.glVertexAttribPointer(1, 4, GL11.GL_FLOAT, false, STRIDE_BYTES, 3L * Float.BYTES);
            GL20.glEnableVertexAttribArray(2);
            GL20.glVertexAttribPointer(2, 2, GL11.GL_FLOAT, false, STRIDE_BYTES, 7L * Float.BYTES);
            GL20.glEnableVertexAttribArray(3);
            GL20.glVertexAttribPointer(3, 3, GL11.GL_FLOAT, false, STRIDE_BYTES, 9L * Float.BYTES);

            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            GlStateManager._glBindVertexArray(0);
            BufferUploader.reset();
        }

        public void destroy() {
            RenderSystem.assertOnRenderThread();
            GlStateManager._glDeleteVertexArrays(vao);
            GlStateManager._glDeleteBuffers(vbo);
        }
    }

    public final List<SubMesh> subMeshes;

    public CapturedMesh(List<SubMesh> subMeshes) {
        this.subMeshes = List.copyOf(subMeshes);
    }

    public void destroy() {
        for (SubMesh sm : subMeshes) {
            sm.destroy();
        }
    }
}
