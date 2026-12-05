package com.renderpulse.mixin;

import com.renderpulse.client.FrameBudgetTracker;
import com.renderpulse.client.RenderPassContext;
import com.renderpulse.client.hud.GpuHudCache;
import com.renderpulse.client.particle.GpuParticleRenderer;
import com.renderpulse.client.upscale.WorldUpscaler;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks frame start for FrameBudgetTracker / GpuParticleRenderer, starts 3D-only offscreen
 * FSR 1.0 upscaling before Iris renderLevel hooks (priority 500), and guarantees
 * WorldUpscaler / GpuHudCache / GpuParticleRenderer cleanup on render exit (MC 1.21.1).
 */
@Mixin(value = GameRenderer.class, priority = 500)
public abstract class GameRendererUpscaleMixin {

    @Inject(method = "render", at = @At("HEAD"))
    private void renderpulse$onRenderHead(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        FrameBudgetTracker.onFrameStart();
        if (renderLevel) {
            GpuParticleRenderer.onFrameStart();
        }
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void renderpulse$onRenderReturn(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        RenderPassContext.resetLevelRenderDepth();
        WorldUpscaler.ensureEnded();
        GpuHudCache.ensureEnded();
        GpuParticleRenderer.onFrameEnd();
    }

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void renderpulse$onRenderLevelHead(DeltaTracker deltaTracker, CallbackInfo ci) {
        WorldUpscaler.beginWorldPass();
    }
}
