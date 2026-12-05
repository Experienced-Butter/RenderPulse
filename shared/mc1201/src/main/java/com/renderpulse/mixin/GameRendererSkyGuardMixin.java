package com.renderpulse.mixin;

import com.renderpulse.client.OculusCompat;
import com.renderpulse.client.upscale.WorldUpscaler;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents Oculus/Iris MixinGameRenderer (priority 1000) from hijacking offscreen mod
 * renderSky() passes (such as Ars Nouveau SkyTextureHandler at AFTER_SKY) via isSky()
 * when a non-main RenderTarget is bound during 3D FSR upscaling. Without this guard,
 * ExtendedShader redirects the offscreen sky/sun into Oculus's scaled colortex0 using
 * the offscreen native viewport, producing a duplicate 1/scale shifted sun and leaking
 * subsequent offscreen cloud/weather passes into the main scene.
 */
@Mixin(value = GameRenderer.class, priority = 500)
public abstract class GameRendererSkyGuardMixin {

    @Shadow
    private static ShaderInstance positionShader;

    @Shadow
    private static ShaderInstance positionColorShader;

    @Shadow
    private static ShaderInstance positionTexShader;

    @Shadow
    private static ShaderInstance positionTexColorShader;

    @Shadow
    private static ShaderInstance positionColorTexShader;

    @Inject(method = "getPositionShader", at = @At("HEAD"), cancellable = true)
    private static void renderpulse$guardOffscreenPositionShader(CallbackInfoReturnable<ShaderInstance> cir) {
        if (positionShader != null && WorldUpscaler.isOffscreenTargetBound()
                && OculusCompat.isShaderPackInUse() && !OculusCompat.isRenderingShadows()) {
            cir.setReturnValue(positionShader);
        }
    }

    @Inject(method = "getPositionColorShader", at = @At("HEAD"), cancellable = true)
    private static void renderpulse$guardOffscreenPositionColorShader(CallbackInfoReturnable<ShaderInstance> cir) {
        if (positionColorShader != null && WorldUpscaler.isOffscreenTargetBound()
                && OculusCompat.isShaderPackInUse() && !OculusCompat.isRenderingShadows()) {
            cir.setReturnValue(positionColorShader);
        }
    }

    @Inject(method = "getPositionTexShader", at = @At("HEAD"), cancellable = true)
    private static void renderpulse$guardOffscreenPositionTexShader(CallbackInfoReturnable<ShaderInstance> cir) {
        if (positionTexShader != null && WorldUpscaler.isOffscreenTargetBound()
                && OculusCompat.isShaderPackInUse() && !OculusCompat.isRenderingShadows()) {
            cir.setReturnValue(positionTexShader);
        }
    }

    @Inject(method = "getPositionTexColorShader", at = @At("HEAD"), cancellable = true)
    private static void renderpulse$guardOffscreenPositionTexColorShader(CallbackInfoReturnable<ShaderInstance> cir) {
        if (positionTexColorShader != null && WorldUpscaler.isOffscreenTargetBound()
                && OculusCompat.isShaderPackInUse() && !OculusCompat.isRenderingShadows()) {
            cir.setReturnValue(positionTexColorShader);
        }
    }

    @Inject(method = "getPositionColorTexShader", at = @At("HEAD"), cancellable = true)
    private static void renderpulse$guardOffscreenPositionColorTexShader(CallbackInfoReturnable<ShaderInstance> cir) {
        if (positionColorTexShader != null && WorldUpscaler.isOffscreenTargetBound()
                && OculusCompat.isShaderPackInUse() && !OculusCompat.isRenderingShadows()) {
            cir.setReturnValue(positionColorTexShader);
        }
    }
}
