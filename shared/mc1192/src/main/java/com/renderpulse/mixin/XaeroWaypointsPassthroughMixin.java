package com.renderpulse.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.renderpulse.client.hud.GpuHudCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Excludes Xaero's Minimap in-world 2D waypoints from low-frequency GpuHudCache capture (MC 1.19.2)
 * and replays them at 100% native game FPS right under the composited HUD.
 * Uses an explicit descriptor with require = 0 so future Xaero signature changes never crash startup.
 */
@Pseudo
@Mixin(targets = "xaero.common.events.ClientEvents", remap = false)
public abstract class XaeroWaypointsPassthroughMixin {

    @Inject(
            method = "handleRenderGameOverlayEventPre(Lcom/mojang/blaze3d/vertex/PoseStack;F)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void renderpulse$onXaeroWaypointsOverlayPre(PoseStack poseStack, float partialTicks, CallbackInfo ci) {
        if (GpuHudCache.isCapturing() && !GpuHudCache.isRenderingXaeroWaypointsLive()) {
            if (GpuHudCache.registerXaeroWaypointsHost(this)) {
                ci.cancel();
            }
        }
    }
}
