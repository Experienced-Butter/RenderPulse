package com.renderpulse.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.renderpulse.client.FrameBudgetTracker;
import com.renderpulse.client.RenderPassContext;
import com.renderpulse.client.hud.GpuHudCache;
import com.renderpulse.client.particle.GpuParticleRenderer;
import com.renderpulse.client.upscale.WorldUpscaler;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks frame start for FrameBudgetTracker / GpuParticleRenderer, starts 3D-only offscreen
 * FSR 1.0 upscaling before Iris/Oculus renderLevel hooks (priority 500), and guarantees
 * WorldUpscaler / GpuHudCache state cleanup if any mod cancels renderLevel or Gui.render.
 */
@Mixin(value = GameRenderer.class, priority = 500)
public abstract class GameRendererUpscaleMixin {

    @Inject(method = "render", at = @At("HEAD"))
    private void renderpulse$onRenderHead(float partialTick, long nanoTime, boolean renderLevel, CallbackInfo ci) {
        FrameBudgetTracker.onFrameStart();
        if (renderLevel) {
            GpuParticleRenderer.onFrameStart();
        }
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void renderpulse$onRenderReturn(float partialTick, long nanoTime, boolean renderLevel, CallbackInfo ci) {
        RenderPassContext.resetLevelRenderDepth();
        WorldUpscaler.ensureEnded();
        GpuHudCache.ensureEnded();
    }

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void renderpulse$onRenderLevelHead(float partialTick, long finishTimeNano, PoseStack poseStack, CallbackInfo ci) {
        WorldUpscaler.beginWorldPass();
    }
}
