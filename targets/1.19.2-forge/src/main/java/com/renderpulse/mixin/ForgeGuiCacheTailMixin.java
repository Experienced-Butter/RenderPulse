package com.renderpulse.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.renderpulse.client.hud.GpuHudCache;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts ForgeGui.render RETURN (at priority 50000, after all mod overlays)
 * so offscreen HUD captures include trailing mod HUDs without flicker.
 */
@Mixin(value = ForgeGui.class, priority = 50000)
public abstract class ForgeGuiCacheTailMixin {

    @Inject(method = "render", at = @At("RETURN"))
    private void renderpulse$onForgeGuiRenderReturn(PoseStack poseStack, float partialTick, CallbackInfo ci) {
        GpuHudCache.onForgeGuiRenderReturn(poseStack, partialTick);
    }
}
