package com.renderpulse.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.renderpulse.client.BerCullingHelper;
import com.renderpulse.client.ProxyCubeRenderer;
import com.renderpulse.client.RenderPulseProfiler;
import com.renderpulse.client.bercache.BerMeshCacheManager;
import com.renderpulse.client.hiz.HiZOcclusionCuller;
import com.renderpulse.client.instancing.InstancedBerRenderer;
import com.renderpulse.config.RenderPulseConfigData;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts BlockEntityRenderer execution to apply distance/screen-size LOD culling
 * and gather per-type timing telemetry when the HUD profiler is active.
 */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherMixin {

    @Shadow
    public Camera camera;

    @Unique
    private static final ThreadLocal<Long> renderpulse$startNs = new ThreadLocal<>();

    @Unique
    private static final ThreadLocal<Boolean> renderpulse$pushedFade = new ThreadLocal<>();

    @Inject(
            method = "setupAndRender",
            at = @At("HEAD"),
            cancellable = true
    )
    private static <T extends BlockEntity> void renderpulse$onSetupAndRenderHead(
            BlockEntityRenderer<T> renderer,
            T blockEntity,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            CallbackInfo ci
    ) {
        if (BerCullingHelper.isNonMainWorldBlockEntity(blockEntity)) {
            return;
        }
        Camera cam = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera();
        BerCullingHelper.Decision decision = BerCullingHelper.evaluate(blockEntity, renderer, cam);
        if (decision == BerCullingHelper.Decision.CULL) {
            RenderPulseProfiler.recordBerCulled();
            ci.cancel();
            return;
        }
        if (decision == BerCullingHelper.Decision.RENDER_PROXY) {
            ProxyCubeRenderer.renderProxy(blockEntity, poseStack, bufferSource,
                    RenderPulseProfiler.getTypeId(blockEntity.getType()));
            RenderPulseProfiler.recordBerCulled();
            ci.cancel();
            return;
        }
        if (HiZOcclusionCuller.isActive() && !BerCullingHelper.isNeverCull(blockEntity)) {
            AABB aabb = BerCullingHelper.getRenderBoundingBox(renderer, blockEntity);
            if (aabb == null || aabb.getXsize() > 64.0 || aabb.getYsize() > 64.0 || aabb.getZsize() > 64.0) {
                aabb = new AABB(blockEntity.getBlockPos()).inflate(1.5);
            }
            if (HiZOcclusionCuller.testAndSubmitBer(blockEntity.getBlockPos().asLong(), aabb)) {
                RenderPulseProfiler.recordBerCulled();
                ci.cancel();
                return;
            }
        }
        if (BerMeshCacheManager.tryHandleCached(blockEntity, renderer, partialTick)) {
            ci.cancel();
            return;
        }
        float fadeScale = BerCullingHelper.getSmoothFadeScale(blockEntity, renderer, cam);
        if (fadeScale < 0.999f) {
            poseStack.pushPose();
            poseStack.translate(0.5, 0.5, 0.5);
            poseStack.scale(fadeScale, fadeScale, fadeScale);
            poseStack.translate(-0.5, -0.5, -0.5);
            renderpulse$pushedFade.set(Boolean.TRUE);
        } else if (InstancedBerRenderer.trySubmitInstanced(blockEntity, renderer, partialTick, cam)) {
            ci.cancel();
            return;
        }
        if (RenderPulseConfigData.showProfilerHud || com.renderpulse.client.RenderPulseBenchmark.isRunning()) {
            renderpulse$startNs.set(System.nanoTime());
        }
    }

    @Inject(
            method = "setupAndRender",
            at = @At("RETURN")
    )
    private static <T extends BlockEntity> void renderpulse$onSetupAndRenderReturn(
            BlockEntityRenderer<T> renderer,
            T blockEntity,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            CallbackInfo ci
    ) {
        if (Boolean.TRUE.equals(renderpulse$pushedFade.get())) {
            renderpulse$pushedFade.remove();
            poseStack.popPose();
        }
        Long start = renderpulse$startNs.get();
        if (start != null) {
            renderpulse$startNs.remove();
            RenderPulseProfiler.recordBerRendered(blockEntity.getType(), System.nanoTime() - start);
        }
    }
}
