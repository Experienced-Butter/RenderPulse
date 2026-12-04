package com.renderpulse.mixin;

import com.renderpulse.client.hud.GpuHudCache;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts Gui.render RETURN (priority 50000, after all mod HUD layers) so offscreen
 * HUD captures include trailing FPS/telemetry overlays cleanly (MC 1.21.1).
 */
@Mixin(value = Gui.class, priority = 50000)
public abstract class GuiCacheTailMixin {

    @Inject(method = "render", at = @At("RETURN"))
    private void renderpulse$onGuiRenderReturn(GuiGraphics guiGraphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        GpuHudCache.onForgeGuiRenderReturn(guiGraphics, deltaTracker.getGameTimeDeltaPartialTick(false));
    }
}
