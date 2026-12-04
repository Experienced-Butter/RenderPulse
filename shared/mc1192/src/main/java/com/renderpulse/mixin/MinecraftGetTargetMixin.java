package com.renderpulse.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.renderpulse.client.hud.GpuHudCache;
import com.renderpulse.client.upscale.WorldUpscaler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Redirects Minecraft.getMainRenderTarget() to:
 * 1) the active offscreen HUD target during GpuHudCache capture, or
 * 2) the scaled 3D world target during GameRenderer.renderLevel() when WorldUpscaler is active.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftGetTargetMixin {

    @Inject(method = "getMainRenderTarget", at = @At("HEAD"), cancellable = true)
    private void renderpulse$onGetMainRenderTarget(CallbackInfoReturnable<RenderTarget> cir) {
        RenderTarget hudTarget = GpuHudCache.getActiveHudCaptureTarget();
        if (hudTarget != null) {
            cir.setReturnValue(hudTarget);
            return;
        }
        RenderTarget worldTarget = WorldUpscaler.getActiveWorldTarget();
        if (worldTarget != null) {
            cir.setReturnValue(worldTarget);
        }
    }
}
