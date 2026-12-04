package com.renderpulse.mixin;

import com.renderpulse.client.hud.GpuHudCache;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts Gui.render HEAD (priority 50) on Fabric 1.20.1 for offscreen HUD FBO caching.
 */
@Mixin(value = Gui.class, priority = 50)
public abstract class GuiCacheMixin {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void renderpulse$onGuiRenderHead(GuiGraphics guiGraphics, float partialTick, CallbackInfo ci) {
        if (GpuHudCache.onForgeGuiRenderHead(guiGraphics, partialTick)) {
            ci.cancel();
        }
    }

    @Inject(method = "renderVignette", at = @At("HEAD"), cancellable = true)
    private void renderpulse$onRenderVignette(GuiGraphics guiGraphics, Entity entity, CallbackInfo ci) {
        if (GpuHudCache.isCapturing()) {
            ci.cancel();
        }
    }
}
