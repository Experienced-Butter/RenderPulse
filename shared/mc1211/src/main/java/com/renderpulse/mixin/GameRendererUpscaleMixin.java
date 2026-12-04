package com.renderpulse.mixin;

import com.renderpulse.client.FrameBudgetTracker;
import com.renderpulse.client.particle.GpuParticleRenderer;
import com.renderpulse.client.upscale.WorldUpscaler;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks frame start for FrameBudgetTracker / GpuParticleRenderer and brackets GameRenderer.renderLevel
 * with 3D-only offscreen FSR 1.0 upscaling without mutating Window dimensions (MC 1.21.1).
 */
@Mixin(GameRenderer.class)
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
        WorldUpscaler.ensureEnded();
    }

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void renderpulse$onRenderLevelHead(DeltaTracker deltaTracker, CallbackInfo ci) {
        WorldUpscaler.beginWorldPass();
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void renderpulse$onRenderLevelReturn(DeltaTracker deltaTracker, CallbackInfo ci) {
        WorldUpscaler.endWorldPass();
    }
}
