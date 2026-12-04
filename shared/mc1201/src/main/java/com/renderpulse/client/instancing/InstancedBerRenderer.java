package com.renderpulse.client.instancing;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.PoseStack;
import com.renderpulse.platform.RenderPulsePlatform;
import com.renderpulse.client.OculusCompat;
import com.renderpulse.client.RenderPulseProfiler;
import com.renderpulse.client.gl.PersistentRingBuffer;
import com.renderpulse.config.RenderPulseConfigData;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.BuiltInRegistries;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GL40;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * GPU-Driven BlockEntity Instanced Batch Renderer:
 * Captures static BER geometry once per BlockState into GPU VBOs,
 * skips per-frame Java BER logic for eligible static instances, and renders
 * entire batches via glDrawArraysInstanced at AFTER_BLOCK_ENTITIES using
 * Minecraft's actual lightmap texture.
 */
public final class InstancedBerRenderer {

    private static final String[] INSTANCING_PREFIXES = {
            "minecraft:chest",
            "minecraft:trapped_chest",
            "minecraft:ender_chest",
            "minecraft:bed",
            "minecraft:shulker_box",
            "minecraft:bell",
            "minecraft:skull",
            "ironchest:"
    };

    private static final String VERT_SRC = """
            #version 330 core
            layout(location = 0) in vec3 inPos;
            layout(location = 1) in vec4 inColor;
            layout(location = 2) in vec2 inUv;
            layout(location = 3) in vec3 inNormal;
            layout(location = 4) in vec3 instOffset;
            layout(location = 5) in vec2 instLight;

            uniform mat4 uView;
            uniform mat4 uProj;

            out vec4 vColor;
            out vec2 vUv;
            out vec2 vLightUv;

            void main() {
                vec3 worldRel = inPos + instOffset;
                gl_Position = uProj * uView * vec4(worldRel, 1.0);
                float dirShade = 0.75 + 0.25 * max(0.0, dot(normalize(inNormal), normalize(vec3(0.2, 1.0, 0.25))));
                vColor = vec4(inColor.rgb * dirShade, inColor.a);
                vUv = inUv;
                vLightUv = (instLight * 15.0 + 0.5) / 16.0;
            }
            """;

    private static final String FRAG_SRC = """
            #version 330 core
            in vec4 vColor;
            in vec2 vUv;
            in vec2 vLightUv;
            out vec4 fragColor;

            uniform sampler2D uTex;
            uniform sampler2D uLightmap;

            void main() {
                vec4 tex = texture(uTex, vUv);
                if (tex.a < 0.1) discard;
                vec3 lm = texture(uLightmap, vLightUv).rgb;
                fragColor = vec4(tex.rgb * vColor.rgb * lm, tex.a * vColor.a);
            }
            """;

    private static final class FloatBatch {
        float[] data = new float[256 * 5];
        int floatCount = 0;

        void add(float rx, float ry, float rz, float bl, float sl) {
            if (floatCount + 5 > data.length) {
                data = Arrays.copyOf(data, data.length * 2);
            }
            int i = floatCount;
            data[i] = rx;
            data[i + 1] = ry;
            data[i + 2] = rz;
            data[i + 3] = bl;
            data[i + 4] = sl;
            floatCount = i + 5;
        }

        int instanceCount() {
            return floatCount / 5;
        }

        void clear() {
            floatCount = 0;
        }
    }

    private static final int MAX_CAPTURES_PER_FRAME = 2;
    private static final int MAX_INDIRECT_COMMANDS = 256;

    private static final IdentityHashMap<BlockState, CapturedMesh> MESH_CACHE = new IdentityHashMap<>();
    private static final IdentityHashMap<BlockEntityType<?>, Boolean> ELIGIBLE_CACHE = new IdentityHashMap<>();
    private static final IdentityHashMap<BlockState, Boolean> UNSUPPORTED_STATES = new IdentityHashMap<>();
    private static final IdentityHashMap<CapturedMesh, FloatBatch> FRAME_BATCHES = new IdentityHashMap<>();

    private static final PersistentRingBuffer RING = new PersistentRingBuffer(2 * 1024 * 1024);
    private static final IntBuffer INDIRECT_CMD_BUF = BufferUtils.createIntBuffer(MAX_INDIRECT_COMMANDS * 4);

    private static int program = 0;
    private static int indirectCmdVbo = 0;
    private static boolean indirectSupported = false;
    private static boolean initFailed = false;
    private static final FloatBuffer MAT_BUF = BufferUtils.createFloatBuffer(16);
    private static int frameInstanceCount = 0;
    private static int capturesThisFrame = 0;

    private static volatile int lastInstancedCount = 0;
    private static volatile int lastBatchCount = 0;

    private InstancedBerRenderer() {}

    public static int getLastInstancedCount() { return lastInstancedCount; }
    public static int getLastBatchCount() { return lastBatchCount; }
    public static boolean isPersistentBufferActive() { return RING.isPersistentActive(); }
    public static boolean isIndirectDrawActive() { return indirectSupported && indirectCmdVbo != 0; }

    public static boolean isInstancingActive() {
        return RenderPulseConfigData.masterEnabled
                && RenderPulseConfigData.enableGpuInstancing
                && !initFailed
                && !OculusCompat.isShaderPackInUse();
    }

    public static void invalidateCache() {
        for (CapturedMesh mesh : MESH_CACHE.values()) {
            mesh.destroy();
        }
        MESH_CACHE.clear();
        UNSUPPORTED_STATES.clear();
        ELIGIBLE_CACHE.clear();
        FRAME_BATCHES.clear();
        frameInstanceCount = 0;
        lastInstancedCount = 0;
        lastBatchCount = 0;
    }

    public static void destroyResources() {
        invalidateCache();
        RING.destroy();
        if (indirectCmdVbo != 0) {
            GlStateManager._glDeleteBuffers(indirectCmdVbo);
            indirectCmdVbo = 0;
        }
    }

    public static void onLoggingOut() {
        RenderSystem.recordRenderCall(InstancedBerRenderer::invalidateCache);
    }

    public static void onResourceReload() {
        RenderSystem.recordRenderCall(InstancedBerRenderer::invalidateCache);
    }

    private static boolean isEligibleType(BlockEntityType<?> type) {
        Boolean cached = ELIGIBLE_CACHE.get(type);
        if (cached != null) return cached;
        String id = RenderPulseProfiler.getTypeId(type);
        boolean ok = false;
        if (!id.contains("crystal")) {
            for (String p : INSTANCING_PREFIXES) {
                if (id.equals(p) || id.startsWith(p)) {
                    ok = true;
                    break;
                }
            }
        }
        ELIGIBLE_CACHE.put(type, ok);
        return ok;
    }

    public static <T extends BlockEntity> boolean trySubmitInstanced(
            T be, BlockEntityRenderer<T> renderer, float partialTick, Camera camera
    ) {
        if (!isInstancingActive()) return false;
        if (!isEligibleType(be.getType())) return false;

        // Dynamic state guards: fall back to vanilla during animations or per-instance custom skins
        if (be instanceof ChestBlockEntity chest && chest.getOpenNess(partialTick) > 0.001f) return false;
        if (be instanceof EnderChestBlockEntity ender && ender.getOpenNess(partialTick) > 0.001f) return false;
        if (be instanceof ShulkerBoxBlockEntity shulker && shulker.getProgress(partialTick) > 0.001f) return false;
        if (be instanceof BellBlockEntity bell && bell.shaking) return false;
        if (be instanceof SkullBlockEntity skull) {
            if (skull.getOwnerProfile() != null) return false;
            String blockId = String.valueOf(BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()));
            if (blockId.contains("dragon")) return false;
        }

        BlockState state = be.getBlockState();
        if (Boolean.TRUE.equals(UNSUPPORTED_STATES.get(state))) return false;

        CapturedMesh mesh = MESH_CACHE.get(state);
        if (mesh == null) {
            if (capturesThisFrame >= MAX_CAPTURES_PER_FRAME) {
                return false;
            }
            capturesThisFrame++;
            mesh = captureState(be, renderer, partialTick);
            if (mesh == null) {
                UNSUPPORTED_STATES.put(state, Boolean.TRUE);
                return false;
            }
            MESH_CACHE.put(state, mesh);
        }

        BlockPos pos = be.getBlockPos();
        Vec3 cam = camera.getPosition();
        float rx = (float) (pos.getX() - cam.x);
        float ry = (float) (pos.getY() - cam.y);
        float rz = (float) (pos.getZ() - cam.z);

        int packedLight = be.getLevel() != null
                ? LevelRenderer.getLightColor(be.getLevel(), pos)
                : 0x00F000F0;
        float blockL = ((packedLight & 0xFFFF) >> 4) / 15.0f;
        float skyL = (((packedLight >> 16) & 0xFFFF) >> 4) / 15.0f;

        FRAME_BATCHES.computeIfAbsent(mesh, k -> new FloatBatch())
                .add(rx, ry, rz, blockL, skyL);
        frameInstanceCount++;
        return true;
    }

    private static <T extends BlockEntity> CapturedMesh captureState(T be, BlockEntityRenderer<T> renderer, float partialTick) {
        try {
            CaptureBufferSource cap = new CaptureBufferSource();
            PoseStack cleanPose = new PoseStack();
            renderer.render(be, partialTick, cleanPose, cap, 0x00F000F0, OverlayTexture.NO_OVERLAY);
            return cap.buildMesh();
        } catch (Throwable t) {
            RenderPulsePlatform.LOGGER.warn("RenderPulse GPU Instancing skipped unsupported BER {}: {}",
                    RenderPulseProfiler.getTypeId(be.getType()), t.getMessage());
            return null;
        }
    }

    public static void onRenderLevelStage(PoseStack poseStack, Matrix4f projectionMatrix) {

        if (frameInstanceCount == 0) {
            capturesThisFrame = 0;
            lastInstancedCount = 0;
            lastBatchCount = 0;
            return;
        }

        if (!ensureProgram() || !RING.ensureInitialized()) {
            clearFrameBatches();
            lastInstancedCount = 0;
            lastBatchCount = 0;
            return;
        }

        int totalInst = 0;
        int batches = 0;
        Minecraft mc = Minecraft.getInstance();
        RING.beginFrame();
        boolean useIndirect = isIndirectDrawActive();

        try {
            BufferUploader.reset();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();

            mc.gameRenderer.lightTexture().turnOnLightLayer();
            int lightmapTexId = RenderSystem.getShaderTexture(2);

            GlStateManager._glUseProgram(program);
            uploadMat4("uView", poseStack.last().pose());
            uploadMat4("uProj", projectionMatrix);
            GL20.glUniform1i(GL20.glGetUniformLocation(program, "uTex"), 0);
            GL20.glUniform1i(GL20.glGetUniformLocation(program, "uLightmap"), 1);

            GlStateManager._activeTexture(GL13.GL_TEXTURE1);
            GlStateManager._bindTexture(lightmapTexId);

            if (useIndirect) {
                INDIRECT_CMD_BUF.clear();
                int cmdCount = 0;
                for (Map.Entry<CapturedMesh, FloatBatch> entry : FRAME_BATCHES.entrySet()) {
                    int c = entry.getValue().instanceCount();
                    if (c <= 0) continue;
                    for (CapturedMesh.SubMesh sm : entry.getKey().subMeshes) {
                        if (cmdCount >= MAX_INDIRECT_COMMANDS) break;
                        INDIRECT_CMD_BUF.put(sm.vertexCount).put(c).put(0).put(0);
                        cmdCount++;
                    }
                }
                INDIRECT_CMD_BUF.flip();
                GL15.glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, indirectCmdVbo);
                GL15.glBufferData(GL40.GL_DRAW_INDIRECT_BUFFER, INDIRECT_CMD_BUF, GL15.GL_STREAM_DRAW);
            }

            int ringVbo = RING.getBufferId();
            int cmdIdx = 0;
            for (Map.Entry<CapturedMesh, FloatBatch> entry : FRAME_BATCHES.entrySet()) {
                FloatBatch batch = entry.getValue();
                int count = batch.instanceCount();
                if (count <= 0) continue;

                long byteOffset = RING.writeFloats(batch.data, batch.floatCount);
                if (byteOffset < 0L) {
                    cmdIdx += entry.getKey().subMeshes.size();
                    continue;
                }

                totalInst += count;

                for (CapturedMesh.SubMesh sm : entry.getKey().subMeshes) {
                    AbstractTexture tex = mc.getTextureManager().getTexture(sm.texture);
                    GlStateManager._activeTexture(GL13.GL_TEXTURE0);
                    GlStateManager._bindTexture(tex.getId());

                    GlStateManager._glBindVertexArray(sm.vao);
                    GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, ringVbo);
                    // attr 4: instOffset (3f)
                    GL20.glEnableVertexAttribArray(4);
                    GL20.glVertexAttribPointer(4, 3, GL11.GL_FLOAT, false, 5 * Float.BYTES, byteOffset);
                    GL33.glVertexAttribDivisor(4, 1);
                    // attr 5: instLight (2f)
                    GL20.glEnableVertexAttribArray(5);
                    GL20.glVertexAttribPointer(5, 2, GL11.GL_FLOAT, false, 5 * Float.BYTES, byteOffset + 3L * Float.BYTES);
                    GL33.glVertexAttribDivisor(5, 1);

                    if (useIndirect && cmdIdx < MAX_INDIRECT_COMMANDS) {
                        GL40.glDrawArraysIndirect(GL11.GL_TRIANGLES, (long) cmdIdx * 16L);
                    } else {
                        GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, sm.vertexCount, count);
                    }
                    cmdIdx++;
                    batches++;
                }
            }
        } catch (Throwable t) {
            RenderPulsePlatform.LOGGER.error("GPU Instancing batch draw failed; disabling.", t);
            initFailed = true;
        } finally {
            RING.endFrame();
            if (useIndirect) {
                GL15.glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, 0);
            }
            GlStateManager._activeTexture(GL13.GL_TEXTURE1);
            GlStateManager._bindTexture(0);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            GlStateManager._bindTexture(0);
            GlStateManager._glBindVertexArray(0);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            GlStateManager._glUseProgram(0);
            BufferUploader.reset();
            RenderSystem.enableCull();

            clearFrameBatches();
            lastInstancedCount = totalInst;
            lastBatchCount = batches;
        }
    }

    private static void clearFrameBatches() {
        for (FloatBatch b : FRAME_BATCHES.values()) {
            b.clear();
        }
        frameInstanceCount = 0;
        capturesThisFrame = 0;
    }

    private static void uploadMat4(String name, Matrix4f mat) {
        MAT_BUF.clear();
        mat.get(MAT_BUF);
        MAT_BUF.rewind();
        GL20.glUniformMatrix4fv(GL20.glGetUniformLocation(program, name), false, MAT_BUF);
    }

    private static boolean ensureProgram() {
        if (initFailed) return false;
        if (program != 0) return true;
        try {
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
            indirectSupported = GL.getCapabilities().OpenGL43;
            if (indirectSupported && indirectCmdVbo == 0) {
                indirectCmdVbo = GlStateManager._glGenBuffers();
            }
            return true;
        } catch (Throwable t) {
            RenderPulsePlatform.LOGGER.error("Failed to init GPU Instancing shader", t);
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
