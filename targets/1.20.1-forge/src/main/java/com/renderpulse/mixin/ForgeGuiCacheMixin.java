package com.renderpulse.mixin;

import com.renderpulse.client.hud.GpuHudCache;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts ForgeGui.render HEAD (at priority 50, before all mod overlays) to serve cached
 * GPU HUD FBO composites on unchanged or burst-throttled intermediate frames.
 */
@Mixin(value = ForgeGui.class, priority = 50)
public abstract class ForgeGuiCacheMixin {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void renderpulse$onForgeGuiRenderHead(GuiGraphics guiGraphics, float partialTick, CallbackInfo ci) {
        if (GpuHudCache.onForgeGuiRenderHead(guiGraphics, partialTick)) {
            ci.cancel();
        }
    }
}
