package com.renderpulse.mixin;

import com.renderpulse.client.hiz.HiZOcclusionCuller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Extends Hi-Z 2.0 GPU occlusion culling to 16x16x16 Embeddium terrain RenderSections
 * right inside DefaultChunkRenderer.getVisibleFaces, skipping fully occluded terrain batches
 * in both main-pass and shader pipelines without touching block face culling or Oculus shadow pass.
 */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.DefaultChunkRenderer", remap = false)
public abstract class EmbeddiumHiZMixin {

    @Inject(method = "getVisibleFaces(IIIIII)I", at = @At("HEAD"), cancellable = true, require = 0)
    private static void renderpulse$onGetVisibleFaces(
            int originX, int originY, int originZ,
            int chunkX, int chunkY, int chunkZ,
            CallbackInfoReturnable<Integer> cir
    ) {
        if (HiZOcclusionCuller.isChunkHiZActive()
                && HiZOcclusionCuller.testAndSubmitChunkSection(chunkX, chunkY, chunkZ)) {
            cir.setReturnValue(0);
        }
    }
}
