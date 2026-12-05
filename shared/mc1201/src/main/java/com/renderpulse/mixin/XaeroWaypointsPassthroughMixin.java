package com.renderpulse.mixin;

import com.renderpulse.client.hud.GpuHudCache;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Excludes Xaero's Minimap in-world 2D waypoints from low-frequency GpuHudCache capture (MC 1.20.1)
 * and replays them at 100% native game FPS right under the composited HUD.
 * Explicit descriptors cover both Mojang/SRG and Fabric Intermediary without risking signature mismatch crashes.
 */
@Pseudo
@Mixin(targets = "xaero.common.events.ClientEvents", remap = false)
public abstract class XaeroWaypointsPassthroughMixin {

    @Inject(
            method = {
                    "handleRenderGameOverlayEventPre(Lnet/minecraft/client/gui/GuiGraphics;F)V",
                    "handleRenderGameOverlayEventPre(Lnet/minecraft/class_332;F)V"
            },
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void renderpulse$onXaeroWaypointsOverlayPre(GuiGraphics guiGraphics, float partialTicks, CallbackInfo ci) {
        if (GpuHudCache.isCapturing() && !GpuHudCache.isRenderingXaeroWaypointsLive()) {
            if (GpuHudCache.registerXaeroWaypointsHost(this)) {
                ci.cancel();
            }
        }
    }
}
