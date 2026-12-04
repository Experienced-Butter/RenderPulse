package com.renderpulse.mixin;

import com.renderpulse.client.RenderPulseHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Renders the RenderPulse Profiler HUD right before GuiCacheTailMixin (priority 50000) finishes Gui.render.
 */
@Mixin(value = Gui.class, priority = 49000)
public abstract class ForgeHudOverlayMixin {

    @Inject(method = "render", at = @At("RETURN"))
    private void renderpulse$onGuiRenderOverlay(GuiGraphics guiGraphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        RenderPulseHud.renderProfilerOverlay(guiGraphics);
    }
}
