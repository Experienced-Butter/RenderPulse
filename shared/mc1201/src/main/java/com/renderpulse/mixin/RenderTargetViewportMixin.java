package com.renderpulse.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.renderpulse.client.OculusCompat;
import com.renderpulse.client.upscale.WorldUpscaler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tracks offscreen RenderTarget bindings during 3D FSR upscaling and safely restores
 * worldTarget's scaled glViewport on bindWrite(false) without ever clobbering Oculus/Iris
 * shadow map viewports (e.g. 2048x2048) or shader sub-viewports.
 */
@Mixin(RenderTarget.class)
public abstract class RenderTargetViewportMixin {

    @Shadow
    public int viewWidth;

    @Shadow
    public int viewHeight;

    @Shadow
    public int frameBufferId;

    @Inject(method = "_bindWrite", at = @At("TAIL"))
    private void renderpulse$ensureUpscaledViewport(boolean setViewport, CallbackInfo ci) {
        RenderTarget wt = WorldUpscaler.getActiveWorldTarget();
        if (wt == null) {
            return;
        }
        if (OculusCompat.isRenderingShadows()) {
            // Preserve Oculus/Iris shadow map viewport when ExtendedShader.clear() or
            // IrisChunkProgramOverrides.unbindFramebuffer() calls mainTarget.bindWrite(false).
            return;
        }
        boolean wasOffscreen = WorldUpscaler.isOffscreenFlagRaw();
        if ((Object) this != wt) {
            WorldUpscaler.setOffscreenTargetBound(true, this.frameBufferId);
            if (!setViewport
                    && GlStateManager.Viewport.x() == 0
                    && GlStateManager.Viewport.y() == 0
                    && GlStateManager.Viewport.width() == wt.viewWidth
                    && GlStateManager.Viewport.height() == wt.viewHeight) {
                GlStateManager._viewport(0, 0, this.viewWidth, this.viewHeight);
            }
        } else {
            WorldUpscaler.setOffscreenTargetBound(false, -1);
            if (!setViewport && (wasOffscreen
                    || (GlStateManager.Viewport.x() == 0
                    && GlStateManager.Viewport.y() == 0
                    && GlStateManager.Viewport.width() == WorldUpscaler.getNativeWidth()
                    && GlStateManager.Viewport.height() == WorldUpscaler.getNativeHeight()))) {
                GlStateManager._viewport(0, 0, this.viewWidth, this.viewHeight);
            }
        }
    }
}
