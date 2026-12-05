package com.renderpulse.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.renderpulse.client.bercache.ShadowBerCacheBridge;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hooks legacy Oculus/Iris 1.6.x (net.coderbot.iris.pipeline.ShadowRenderer) on MC 1.20.1
 * so static BER VBO cache reuse works across both 1.6.x and 1.7.x shader loaders.
 */
@Pseudo
@Mixin(targets = "net.coderbot.iris.pipeline.ShadowRenderer", remap = false)
public abstract class OculusLegacyShadowRendererMixin {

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

    @Inject(method = "renderBlockEntities", at = @At("HEAD"), require = 0)
    private void renderpulse$onRenderShadowBlockEntitiesHead(
            @Coerce Object bufferSource,
            PoseStack poseStack,
            double camX,
            double camY,
            double camZ,
            float partialTick,
            boolean hasEntityFrustum,
            CallbackInfoReturnable<Integer> cir
    ) {
        renderpulse$shadowBerStartNs = System.nanoTime();
        ShadowBerCacheBridge.beginShadowBlockEntities(camX, camY, camZ, false);
    }

    @Inject(method = "renderBlockEntities", at = @At("RETURN"), require = 0)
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
