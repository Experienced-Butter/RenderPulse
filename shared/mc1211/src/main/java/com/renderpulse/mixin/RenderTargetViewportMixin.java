package com.renderpulse.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.renderpulse.client.upscale.WorldUpscaler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ensures glViewport always matches the bound RenderTarget's viewWidth/viewHeight when
 * WorldUpscaler is active and vanilla/mods call bindWrite(false) after clearing or
 * processing a full-resolution target (e.g. LevelRenderer entityTarget / outline).
 */
@Mixin(RenderTarget.class)
public abstract class RenderTargetViewportMixin {

    @Shadow
    public int viewWidth;

    @Shadow
    public int viewHeight;

    @Inject(method = "_bindWrite", at = @At("TAIL"))
    private void renderpulse$ensureUpscaledViewport(boolean setViewport, CallbackInfo ci) {
        if (!setViewport && WorldUpscaler.getActiveWorldTarget() != null) {
            GlStateManager._viewport(0, 0, this.viewWidth, this.viewHeight);
        }
    }
}
