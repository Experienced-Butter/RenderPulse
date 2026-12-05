package com.renderpulse.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.math.Matrix4f;
import com.renderpulse.client.upscale.WorldUpscaler;
import net.minecraft.client.renderer.ShaderInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps ShaderInstance.SCREEN_SIZE and glViewport synchronized with the scaled 3D
 * worldTarget during main-world VertexBuffer draws (excluding offscreen mod targets
 * and Oculus/Iris shadow passes).
 */
@Mixin(VertexBuffer.class)
public abstract class VertexBufferUpscaleMixin {

    @Inject(
            method = "_drawWithShader",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ShaderInstance;apply()V",
                    shift = At.Shift.BEFORE
            )
    )
    private void renderpulse$syncScreenSizeBeforeApply(
            Matrix4f modelView,
            Matrix4f projection,
            ShaderInstance shader,
            CallbackInfo ci
    ) {
        if (shader != null && shader.SCREEN_SIZE != null && WorldUpscaler.isMainWorldDrawActive()) {
            RenderTarget wt = WorldUpscaler.getActiveWorldTarget();
            if (wt != null) {
                shader.SCREEN_SIZE.set((float) wt.viewWidth, (float) wt.viewHeight);
            }
        }
    }

    @Inject(
            method = "_drawWithShader",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ShaderInstance;apply()V",
                    shift = At.Shift.AFTER
            )
    )
    private void renderpulse$guardNativeViewportAfterApply(
            Matrix4f modelView,
            Matrix4f projection,
            ShaderInstance shader,
            CallbackInfo ci
    ) {
        if (WorldUpscaler.isMainWorldDrawActive()) {
            RenderTarget wt = WorldUpscaler.getActiveWorldTarget();
            if (wt != null
                    && GlStateManager.Viewport.x() == 0
                    && GlStateManager.Viewport.y() == 0
                    && GlStateManager.Viewport.width() == WorldUpscaler.getNativeWidth()
                    && GlStateManager.Viewport.height() == WorldUpscaler.getNativeHeight()) {
                GlStateManager._viewport(0, 0, wt.viewWidth, wt.viewHeight);
            }
        }
    }
}
