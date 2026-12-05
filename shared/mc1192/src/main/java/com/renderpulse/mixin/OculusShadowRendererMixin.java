package com.renderpulse.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Matrix4f;
import com.renderpulse.client.bercache.ShadowBerCacheBridge;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hooks Oculus 1.6.x (MC 1.19.2) ShadowRenderer to reuse main-pass static BER VBO caches
 * inside the shadow pass (both opaque and translucent passes) and measure timings.
 */
@Pseudo
@Mixin(targets = "net.coderbot.iris.pipeline.ShadowRenderer", remap = false)
public abstract class OculusShadowRendererMixin {

    @Shadow
    public static Matrix4f MODELVIEW;

    @Shadow
    private boolean shouldRenderTranslucent;

    @Shadow
    private int renderedShadowEntities;

    @Shadow
    private int renderedShadowBlockEntities;

    @Unique
    private long renderpulse$shadowStartNs;

    @Unique
    private long renderpulse$shadowBerStartNs;

    @Unique
    private double renderpulse$shadowBerMs;

    @Inject(method = "renderShadows", at = @At("HEAD"), require = 0)
    private void renderpulse$onRenderShadowsHead(CallbackInfo ci) {
        renderpulse$shadowStartNs = System.nanoTime();
        renderpulse$shadowBerMs = 0.0;
        ShadowBerCacheBridge.onShadowPassStart();
    }

    @Inject(
            method = "renderBlockEntities(Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lcom/mojang/blaze3d/vertex/PoseStack;DDDFZ)I",
            at = @At("HEAD"),
            require = 0
    )
    private void renderpulse$onRenderShadowBlockEntitiesHead(
            MultiBufferSource.BufferSource bufferSource,
            PoseStack poseStack,
            double camX,
            double camY,
            double camZ,
            float partialTick,
            boolean hasEntityFrustum,
            CallbackInfoReturnable<Integer> cir
    ) {
        renderpulse$shadowBerStartNs = System.nanoTime();
        // Oculus 1.6.x 7th parameter is hasEntityFrustum (not onlyLightBlockEntities); always enable shadow BER reuse.
        ShadowBerCacheBridge.beginShadowBlockEntities(camX, camY, camZ, false);
    }

    @Inject(
            method = "renderBlockEntities(Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lcom/mojang/blaze3d/vertex/PoseStack;DDDFZ)I",
            at = @At("RETURN"),
            require = 0
    )
    private void renderpulse$onRenderShadowBlockEntitiesReturn(CallbackInfoReturnable<Integer> cir) {
        renderpulse$shadowBerMs = (System.nanoTime() - renderpulse$shadowBerStartNs) / 1_000_000.0;
    }

    @Inject(
            method = "renderShadows",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/coderbot/iris/pipeline/ShadowRenderer;copyPreTranslucentDepth(Lnet/coderbot/iris/mixin/LevelRendererAccessor;)V"
            ),
            require = 0
    )
    private void renderpulse$onBeforeCopyPreTranslucentDepth(CallbackInfo ci) {
        ShadowBerCacheBridge.drawShadowCached(MODELVIEW, RenderSystem.getProjectionMatrix(), false);
    }

    @Inject(
            method = "renderShadows",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/coderbot/iris/pipeline/ShadowRenderer;copyPreTranslucentDepth(Lnet/coderbot/iris/mixin/LevelRendererAccessor;)V",
                    shift = At.Shift.AFTER
            ),
            require = 0
    )
    private void renderpulse$onAfterCopyPreTranslucentDepth(CallbackInfo ci) {
        if (this.shouldRenderTranslucent) {
            ShadowBerCacheBridge.drawShadowCached(MODELVIEW, RenderSystem.getProjectionMatrix(), true);
        }
    }

    @Inject(method = "renderShadows", at = @At("RETURN"), require = 0)
    private void renderpulse$onRenderShadowsReturn(CallbackInfo ci) {
        double totalMs = (System.nanoTime() - renderpulse$shadowStartNs) / 1_000_000.0;
        ShadowBerCacheBridge.onShadowPassEnd(
                totalMs,
                renderpulse$shadowBerMs,
                this.renderedShadowBlockEntities,
                this.renderedShadowEntities
        );
    }
}
