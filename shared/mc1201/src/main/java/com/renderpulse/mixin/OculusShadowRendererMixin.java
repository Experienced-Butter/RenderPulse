package com.renderpulse.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.renderpulse.client.bercache.ShadowBerCacheBridge;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hooks Oculus/Iris ShadowRenderer to reuse main-pass static BER VBO caches inside the
 * shadow pass (both opaque and translucent passes) and measure shadow-pass BER timings.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.shadows.ShadowRenderer", remap = false)
public abstract class OculusShadowRendererMixin {

    @Shadow
    public static Matrix4f MODELVIEW;

    @Shadow
    public static Matrix4f PROJECTION;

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
            method = "renderBlockEntities(Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/Camera;DDDFZZ)I",
            at = @At("HEAD"),
            require = 0
    )
    private void renderpulse$onRenderShadowBlockEntitiesHead(
            MultiBufferSource.BufferSource bufferSource,
            PoseStack poseStack,
            Camera camera,
            double camX,
            double camY,
            double camZ,
            float partialTick,
            boolean hasEntityFrustum,
            boolean onlyLightBlockEntities,
            CallbackInfoReturnable<Integer> cir
    ) {
        renderpulse$shadowBerStartNs = System.nanoTime();
        ShadowBerCacheBridge.beginShadowBlockEntities(camX, camY, camZ, onlyLightBlockEntities);
    }

    @Inject(
            method = "renderBlockEntities(Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/Camera;DDDFZZ)I",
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
                    target = "Lnet/irisshaders/iris/shadows/ShadowRenderer;copyPreTranslucentDepth(Lnet/irisshaders/iris/mixin/LevelRendererAccessor;)V"
            ),
            require = 0
    )
    private void renderpulse$onBeforeCopyPreTranslucentDepth(CallbackInfo ci) {
        ShadowBerCacheBridge.drawShadowCached(MODELVIEW, PROJECTION, false);
    }

    @Inject(
            method = "renderShadows",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/irisshaders/iris/shadows/ShadowRenderer;copyPreTranslucentDepth(Lnet/irisshaders/iris/mixin/LevelRendererAccessor;)V",
                    shift = At.Shift.AFTER
            ),
            require = 0
    )
    private void renderpulse$onAfterCopyPreTranslucentDepth(CallbackInfo ci) {
        if (this.shouldRenderTranslucent) {
            ShadowBerCacheBridge.drawShadowCached(MODELVIEW, PROJECTION, true);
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
