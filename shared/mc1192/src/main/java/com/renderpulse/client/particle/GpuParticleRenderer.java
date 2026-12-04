package com.renderpulse.client.particle;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.PoseStack;
import com.renderpulse.platform.RenderPulsePlatform;
import com.renderpulse.client.OculusCompat;
import com.renderpulse.client.gl.PersistentRingBuffer;
import com.renderpulse.config.RenderPulseConfigData;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import com.mojang.math.Matrix4f;
import com.mojang.math.Quaternion;
import com.mojang.math.Vector3f;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;

import java.nio.FloatBuffer;
import java.util.Arrays;

/**
 * Modern OpenGL 4.4 GPU-Driven Particle Renderer:
 * Captures SingleQuadParticle instances into primitive float batches during ParticleEngine.render
 * without CPU quad-vertex expansion, streams them via a triple-buffered PersistentRingBuffer,
 * and expands & draws billboards entirely on the GPU via glDrawArraysInstanced.
 */
public final class GpuParticleRenderer {

    public static final int FLOATS_PER_PARTICLE = 16;
    private static final int STRIDE_BYTES = FLOATS_PER_PARTICLE * Float.BYTES;

    private static final String VERT_SRC = """
            #version 330 core
            layout(location = 0) in vec4 inPosSize;
            layout(location = 1) in vec4 inUvRect;
            layout(location = 2) in vec4 inColor;
            layout(location = 3) in vec4 inRollLight;

            uniform mat4 uView;
            uniform mat4 uProj;
            uniform vec3 uCamRight;
            uniform vec3 uCamUp;

            out vec2 vUv;
            out vec4 vColor;
            out vec2 vLightUv;
            out float vLit;

            const vec2 CORNERS[6] = vec2[6](
                vec2(-1.0, -1.0),
                vec2(-1.0,  1.0),
                vec2( 1.0,  1.0),
                vec2(-1.0, -1.0),
                vec2( 1.0,  1.0),
                vec2( 1.0, -1.0)
            );

            void main() {
                int vid = gl_VertexID;
                vec2 c = CORNERS[vid];

                float roll = inRollLight.x;
                vec2 rc = c;
                if (roll != 0.0) {
                    float s = sin(roll);
                    float cs = cos(roll);
                    rc = vec2(c.x * cs - c.y * s, c.x * s + c.y * cs);
                }

                vec3 worldRel = inPosSize.xyz + (uCamRight * rc.x + uCamUp * rc.y) * inPosSize.w;
                gl_Position = uProj * uView * vec4(worldRel, 1.0);

                // Match vanilla SingleQuadParticle UV orientation:
                // (-1,-1)->(u1,v1), (-1,1)->(u1,v0), (1,1)->(u0,v0), (1,-1)->(u0,v1)
                float u = (c.x < 0.0) ? inUvRect.z : inUvRect.x;
                float v = (c.y < 0.0) ? inUvRect.w : inUvRect.y;
                vUv = vec2(u, v);
                vColor = inColor;
                vLightUv = (inRollLight.yz * 15.0 + 0.5) / 16.0;
                vLit = inRollLight.w;
            }
            """;

    private static final String FRAG_SRC = """
            #version 330 core
            in vec2 vUv;
            in vec4 vColor;
            in vec2 vLightUv;
            in float vLit;
            out vec4 fragColor;

            uniform sampler2D uAtlas;
            uniform sampler2D uLightmap;
            uniform float uAlphaCutoff;

            void main() {
                vec4 tex = texture(uAtlas, vUv) * vColor;
                if (tex.a < uAlphaCutoff) discard;
                vec3 lm = (vLit > 0.5) ? vec3(1.0) : texture(uLightmap, vLightUv).rgb;
                fragColor = vec4(tex.rgb * lm, tex.a);
            }
            """;

    private static final class ParticleBatch {
        float[] data = new float[1024 * FLOATS_PER_PARTICLE];
        int floatCount = 0;

        void add(
                float rx, float ry, float rz, float size,
                float u0, float v0, float u1, float v1,
                float r, float g, float b, float a,
                float roll, float blockL, float skyL, float litFlag
        ) {
            if (floatCount + FLOATS_PER_PARTICLE > data.length) {
                data = Arrays.copyOf(data, data.length * 2);
            }
            int i = floatCount;
            data[i] = rx;
            data[i + 1] = ry;
            data[i + 2] = rz;
            data[i + 3] = size;
            data[i + 4] = u0;
            data[i + 5] = v0;
            data[i + 6] = u1;
            data[i + 7] = v1;
            data[i + 8] = r;
            data[i + 9] = g;
            data[i + 10] = b;
            data[i + 11] = a;
            data[i + 12] = roll;
            data[i + 13] = blockL;
            data[i + 14] = skyL;
            data[i + 15] = litFlag;
            floatCount = i + FLOATS_PER_PARTICLE;
        }

        int count() {
            return floatCount / FLOATS_PER_PARTICLE;
        }

        void clear() {
            floatCount = 0;
        }
    }

    private static final PersistentRingBuffer RING = new PersistentRingBuffer(4 * 1024 * 1024);
    private static final ParticleBatch OPAQUE_BATCH = new ParticleBatch();
    private static final ParticleBatch LIT_BATCH = new ParticleBatch();
    private static final ParticleBatch TRANSLUCENT_BATCH = new ParticleBatch();

    private static int program = 0;
    private static int vao = 0;
    private static int uViewLoc = -1;
    private static int uProjLoc = -1;
    private static int uCamRightLoc = -1;
    private static int uCamUpLoc = -1;
    private static int uAtlasLoc = -1;
    private static int uLightmapLoc = -1;
    private static int uAlphaCutoffLoc = -1;

    private static boolean initFailed = false;
    private static boolean capturing = false;
    private static int renderDepth = 0;
    private static final FloatBuffer MAT_BUF = BufferUtils.createFloatBuffer(16);
    private static final Matrix4f COMBINED_VIEW = new Matrix4f();
    private static final Vector3f CAM_RIGHT = new Vector3f();
    private static final Vector3f CAM_UP = new Vector3f();

    private static int accParticlesThisFrame = 0;
    private static int accDrawsThisFrame = 0;
    private static volatile int lastParticlesCount = 0;
    private static volatile int lastDrawCount = 0;

    private GpuParticleRenderer() {}

    public static int getLastParticlesCount() { return lastParticlesCount; }
    public static int getLastDrawCount() { return lastDrawCount; }
    public static boolean isPersistentActive() { return RING.isPersistentActive(); }

    public static boolean isActive() {
        return RenderPulseConfigData.masterEnabled
                && RenderPulseConfigData.enableGpuParticles
                && !initFailed
                && !OculusCompat.isShaderPackInUse();
    }

    public static boolean isCapturing() {
        return capturing;
    }

    public static void onFrameStart() {
        lastParticlesCount = accParticlesThisFrame;
        lastDrawCount = accDrawsThisFrame;
        accParticlesThisFrame = 0;
        accDrawsThisFrame = 0;
        renderDepth = 0;
    }

    public static void beginParticlePass() {
        if (renderDepth++ > 0) return;
        OPAQUE_BATCH.clear();
        LIT_BATCH.clear();
        TRANSLUCENT_BATCH.clear();
        capturing = isActive();
    }

    public static void submit(
            ParticleRenderType type,
            float rx, float ry, float rz, float size,
            float u0, float v0, float u1, float v1,
            float r, float g, float b, float a,
            float roll, int packedLight
    ) {
        if (!capturing) return;
        float blockL = ((packedLight & 0xFFFF) >> 4) / 15.0f;
        float skyL = (((packedLight >> 16) & 0xFFFF) >> 4) / 15.0f;
        if (type == ParticleRenderType.PARTICLE_SHEET_OPAQUE) {
            OPAQUE_BATCH.add(rx, ry, rz, size, u0, v0, u1, v1, r, g, b, a, roll, blockL, skyL, 0.0f);
        } else if (type == ParticleRenderType.PARTICLE_SHEET_LIT) {
            LIT_BATCH.add(rx, ry, rz, size, u0, v0, u1, v1, r, g, b, a, roll, 1.0f, 1.0f, 1.0f);
        } else if (type == ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT) {
            TRANSLUCENT_BATCH.add(rx, ry, rz, size, u0, v0, u1, v1, r, g, b, a, roll, blockL, skyL, 0.0f);
        }
    }

    public static void flushParticlePass(PoseStack poseStack, Camera camera) {
        if (--renderDepth > 0) return;
        renderDepth = 0;
        if (!capturing) return;
        capturing = false;

        int total = OPAQUE_BATCH.count() + LIT_BATCH.count() + TRANSLUCENT_BATCH.count();
        if (total == 0) return;

        if (!ensureProgram() || !RING.ensureInitialized()) {
            OPAQUE_BATCH.clear();
            LIT_BATCH.clear();
            TRANSLUCENT_BATCH.clear();
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        RING.beginFrame();

        try {
            BufferUploader.reset();
            RenderSystem.enableDepthTest();
            RenderSystem.disableCull();

            mc.gameRenderer.lightTexture().turnOnLightLayer();
            int lightmapTexId = RenderSystem.getShaderTexture(2);
            AbstractTexture atlasTex = mc.getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES);

            COMBINED_VIEW.load(RenderSystem.getModelViewMatrix());
            COMBINED_VIEW.multiply(poseStack.last().pose());
            Quaternion camRot = camera.rotation();
            CAM_RIGHT.set(1.0f, 0.0f, 0.0f);
            CAM_RIGHT.transform(camRot);
            CAM_UP.set(0.0f, 1.0f, 0.0f);
            CAM_UP.transform(camRot);

            GlStateManager._glUseProgram(program);
            uploadMat4(uViewLoc, COMBINED_VIEW);
            uploadMat4(uProjLoc, RenderSystem.getProjectionMatrix());
            GL20.glUniform3f(uCamRightLoc, CAM_RIGHT.x(), CAM_RIGHT.y(), CAM_RIGHT.z());
            GL20.glUniform3f(uCamUpLoc, CAM_UP.x(), CAM_UP.y(), CAM_UP.z());
            GL20.glUniform1i(uAtlasLoc, 0);
            GL20.glUniform1i(uLightmapLoc, 1);

            GlStateManager._activeTexture(GL13.GL_TEXTURE1);
            GlStateManager._bindTexture(lightmapTexId);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            GlStateManager._bindTexture(atlasTex.getId());

            GlStateManager._glBindVertexArray(vao);

            if (OPAQUE_BATCH.count() > 0) {
                RenderSystem.depthMask(true);
                RenderSystem.disableBlend();
                GL20.glUniform1f(uAlphaCutoffLoc, 0.1f);
                drawBatch(OPAQUE_BATCH);
            }
            if (LIT_BATCH.count() > 0) {
                RenderSystem.depthMask(true);
                RenderSystem.disableBlend();
                GL20.glUniform1f(uAlphaCutoffLoc, 0.1f);
                drawBatch(LIT_BATCH);
            }
            if (TRANSLUCENT_BATCH.count() > 0) {
                RenderSystem.depthMask(true);
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                GL20.glUniform1f(uAlphaCutoffLoc, 0.004f);
                drawBatch(TRANSLUCENT_BATCH);
            }
        } catch (Throwable t) {
            RenderPulsePlatform.LOGGER.error("GPU Particle Renderer failed; disabling.", t);
            initFailed = true;
        } finally {
            RING.endFrame();
            GlStateManager._activeTexture(GL13.GL_TEXTURE1);
            GlStateManager._bindTexture(0);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            GlStateManager._bindTexture(0);
            GlStateManager._glBindVertexArray(0);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            GlStateManager._glUseProgram(0);
            BufferUploader.reset();
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();

            OPAQUE_BATCH.clear();
            LIT_BATCH.clear();
            TRANSLUCENT_BATCH.clear();
        }
    }

    private static void drawBatch(ParticleBatch batch) {
        int count = batch.count();
        long byteOffset = RING.writeFloats(batch.data, batch.floatCount);
        if (byteOffset < 0L) return;

        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, RING.getBufferId());
        for (int a = 0; a < 4; a++) {
            GL20.glEnableVertexAttribArray(a);
            GL20.glVertexAttribPointer(a, 4, GL11.GL_FLOAT, false, STRIDE_BYTES, byteOffset + (long) a * 16L);
            GL33.glVertexAttribDivisor(a, 1);
        }
        GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, 6, count);
        accParticlesThisFrame += count;
        accDrawsThisFrame++;
    }

    public static void onLoggingOut() {
        RenderSystem.recordRenderCall(GpuParticleRenderer::destroyResources);
    }

    public static void destroyResources() {
        RING.destroy();
        if (vao != 0) {
            GL30.glDeleteVertexArrays(vao);
            vao = 0;
        }
        if (program != 0) {
            GL20.glDeleteProgram(program);
            program = 0;
        }
        OPAQUE_BATCH.clear();
        LIT_BATCH.clear();
        TRANSLUCENT_BATCH.clear();
        lastParticlesCount = 0;
        lastDrawCount = 0;
    }

    private static void uploadMat4(int loc, Matrix4f mat) {
        MAT_BUF.clear();
        mat.store(MAT_BUF);
        MAT_BUF.rewind();
        GL20.glUniformMatrix4fv(loc, false, MAT_BUF);
    }

    private static boolean ensureProgram() {
        if (initFailed) return false;
        if (program != 0 && vao != 0) return true;
        try {
            vao = GL30.glGenVertexArrays();
            int vs = compileShader(GL20.GL_VERTEX_SHADER, VERT_SRC);
            int fs = compileShader(GL20.GL_FRAGMENT_SHADER, FRAG_SRC);
            int prog = GL20.glCreateProgram();
            GL20.glAttachShader(prog, vs);
            GL20.glAttachShader(prog, fs);
            GL20.glLinkProgram(prog);
            if (GL20.glGetProgrami(prog, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
                throw new IllegalStateException(GL20.glGetProgramInfoLog(prog));
            }
            GL20.glDeleteShader(vs);
            GL20.glDeleteShader(fs);
            program = prog;
            uViewLoc = GL20.glGetUniformLocation(program, "uView");
            uProjLoc = GL20.glGetUniformLocation(program, "uProj");
            uCamRightLoc = GL20.glGetUniformLocation(program, "uCamRight");
            uCamUpLoc = GL20.glGetUniformLocation(program, "uCamUp");
            uAtlasLoc = GL20.glGetUniformLocation(program, "uAtlas");
            uLightmapLoc = GL20.glGetUniformLocation(program, "uLightmap");
            uAlphaCutoffLoc = GL20.glGetUniformLocation(program, "uAlphaCutoff");
            return true;
        } catch (Throwable t) {
            RenderPulsePlatform.LOGGER.error("Failed to init GPU Particle Renderer shader", t);
            initFailed = true;
            return false;
        }
    }

    private static int compileShader(int type, String src) {
        int sh = GL20.glCreateShader(type);
        GL20.glShaderSource(sh, src);
        GL20.glCompileShader(sh);
        if (GL20.glGetShaderi(sh, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            throw new IllegalStateException(GL20.glGetShaderInfoLog(sh));
        }
        return sh;
    }
}
