package com.renderpulse.mixin;

import com.renderpulse.client.upscale.WorldUpscaler;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ends 3D-only offscreen FSR 1.0 upscaling at priority 2000 so Iris color-space
 * and final composite passes complete on worldTarget before EASU/RCAS upscales to mainTarget (MC 1.21.1).
 */
@Mixin(value = GameRenderer.class, priority = 2000)
public abstract class GameRendererUpscaleTailMixin {

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void renderpulse$onRenderLevelReturn(DeltaTracker deltaTracker, CallbackInfo ci) {
        WorldUpscaler.endWorldPass();
    }
}
