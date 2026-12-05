package com.renderpulse.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.renderpulse.client.BerCullingHelper;
import com.renderpulse.client.DenseEntityOptimizer;
import com.renderpulse.client.FrameBudgetTracker;
import com.renderpulse.client.RenderPassContext;
import com.renderpulse.client.RenderPulseProfiler;
import com.renderpulse.client.bercache.BerMeshCacheManager;
import com.renderpulse.client.hiz.HiZOcclusionCuller;
import com.renderpulse.client.instancing.InstancedBerRenderer;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import com.mojang.math.Matrix4f;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1. Exposes the active Frustum to BerCullingHelper and triggers end-of-frame profiler snapshots.
 * 2. Coalesces rapid non-urgent background chunk section rebuilds while guaranteeing eventual flush
 *    so block visual states never get stuck out-of-sync.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererChunkMixin {

    @Shadow
    private Frustum cullingFrustum;

    @Shadow
    public abstract void setSectionDirty(int x, int y, int z, boolean important);

    @Unique
    private final Long2LongOpenHashMap renderpulse$lastSectionDirtyMs = new Long2LongOpenHashMap();

    @Unique
    private final LongOpenHashSet renderpulse$deferredSections = new LongOpenHashSet();

    @Unique
    private boolean renderpulse$flushingDeferred = false;

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void renderpulse$onRenderLevelHead(
            PoseStack poseStack,
            float partialTick,
            long finishNanoTime,
            boolean renderBlockOutline,
            Camera camera,
            GameRenderer gameRenderer,
            LightTexture lightTexture,
            Matrix4f projectionMatrix,
            CallbackInfo ci
    ) {
        if (!RenderPassContext.enterLevelRender()) {
            return;
        }
        BerCullingHelper.onFrameStart(Minecraft.getInstance());
        BerCullingHelper.setCurrentFrustum(this.cullingFrustum);
        BerMeshCacheManager.onFrameStart();
        InstancedBerRenderer.onFrameStart();
        DenseEntityOptimizer.onFrameStart();
        RenderPulseProfiler.resetEntityTimingDepth();
        HiZOcclusionCuller.beginFrame(camera, poseStack.last().pose(), projectionMatrix);

        if (!renderpulse$deferredSections.isEmpty()) {
            if (!FrameBudgetTracker.isCachedMasterEnabled()) {
                renderpulse$flushingDeferred = true;
                try {
                    LongIterator it = renderpulse$deferredSections.iterator();
                    while (it.hasNext()) {
                        long key = it.nextLong();
                        it.remove();
                        this.setSectionDirty(SectionPos.x(key), SectionPos.y(key), SectionPos.z(key), false);
                    }
                } finally {
                    renderpulse$flushingDeferred = false;
                }
            } else {
                long nowMs = FrameBudgetTracker.getFrameNowMs();
                long windowMs = FrameBudgetTracker.getCachedCoalesceWindowMs();
                boolean tickFrame = FrameBudgetTracker.hadClientTickThisFrame();
                long thresholdMs = tickFrame ? Math.max(windowMs * 3L, 250L) : windowMs;
                int budget = tickFrame ? 2 : 4;
                renderpulse$flushingDeferred = true;
                try {
                    LongIterator it = renderpulse$deferredSections.iterator();
                    while (it.hasNext() && budget > 0) {
                        long key = it.nextLong();
                        long lastMs = renderpulse$lastSectionDirtyMs.get(key);
                        if (nowMs - lastMs >= thresholdMs) {
                            it.remove();
                            renderpulse$lastSectionDirtyMs.put(key, nowMs);
                            this.setSectionDirty(SectionPos.x(key), SectionPos.y(key), SectionPos.z(key), false);
                            budget--;
                        }
                    }
                } finally {
                    renderpulse$flushingDeferred = false;
                }
            }
        }
    }

    @Inject(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE_STRING",
                    target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V",
                    args = "ldc=destroyProgress"
            )
    )
    private void renderpulse$onAfterBlockEntities(
            PoseStack poseStack,
            float partialTick,
            long finishNanoTime,
            boolean renderBlockOutline,
            Camera camera,
            GameRenderer gameRenderer,
            LightTexture lightTexture,
            Matrix4f projectionMatrix,
            CallbackInfo ci
    ) {
        if (!RenderPassContext.isNestedOrPortalPass()) {
            BerMeshCacheManager.onRenderLevelStageOpaque(camera, poseStack, projectionMatrix);
            InstancedBerRenderer.onRenderLevelStage(poseStack, projectionMatrix);
            HiZOcclusionCuller.onAfterBlockEntitiesStage();
        }
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void renderpulse$onRenderLevelReturn(
            PoseStack poseStack,
            float partialTick,
            long finishNanoTime,
            boolean renderBlockOutline,
            Camera camera,
            GameRenderer gameRenderer,
            LightTexture lightTexture,
            Matrix4f projectionMatrix,
            CallbackInfo ci
    ) {
        if (RenderPassContext.exitLevelRender()) {
            RenderPulseProfiler.onFrameEnd();
        }
    }

    @Inject(method = "blockChanged", at = @At("TAIL"))
    private void renderpulse$onBlockChanged(
            BlockGetter level, BlockPos pos, BlockState oldState, BlockState newState, int flags, CallbackInfo ci
    ) {
        if (pos != null) {
            BerMeshCacheManager.invalidatePos(pos);
        }
    }

    @Inject(method = "allChanged", at = @At("HEAD"))
    private void renderpulse$onAllChanged(CallbackInfo ci) {
        renderpulse$deferredSections.clear();
        renderpulse$lastSectionDirtyMs.clear();
    }

    @Inject(method = "setLevel", at = @At("HEAD"))
    private void renderpulse$onSetLevel(ClientLevel level, CallbackInfo ci) {
        renderpulse$deferredSections.clear();
        renderpulse$lastSectionDirtyMs.clear();
    }

    @Inject(method = "setSectionDirty(IIIZ)V", at = @At("HEAD"), cancellable = true)
    private void renderpulse$onSetSectionDirty(int x, int y, int z, boolean important, CallbackInfo ci) {
        if (important || renderpulse$flushingDeferred || FrameBudgetTracker.isEmbeddiumPresent()) {
            return;
        }
        if (!FrameBudgetTracker.isCachedMasterEnabled()
                || !FrameBudgetTracker.isCachedCoalesceEnabled()) {
            return;
        }
        if (com.renderpulse.client.ModCompatRules.isShipyardChunkCoords(x, z)
                || com.renderpulse.client.SableCompat.isInPlotGrid(Minecraft.getInstance().level, x, z)) {
            return;
        }

        int windowMs = FrameBudgetTracker.getCachedCoalesceWindowMs();
        if (windowMs <= 0) {
            return;
        }

        long key = SectionPos.asLong(x, y, z);
        long nowMs = FrameBudgetTracker.getFrameNowMs();
        long lastMs = renderpulse$lastSectionDirtyMs.get(key);
        if (lastMs != 0L && (nowMs - lastMs) < windowMs) {
            renderpulse$deferredSections.add(key);
            RenderPulseProfiler.recordChunkCoalesced();
            ci.cancel();
            return;
        }

        renderpulse$lastSectionDirtyMs.put(key, nowMs);
        if (renderpulse$lastSectionDirtyMs.size() > 4096) {
            renderpulse$lastSectionDirtyMs.clear();
        }
    }
}
