package com.renderpulse.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.renderpulse.client.bercache.BerMeshCacheManager;
import com.renderpulse.client.hiz.HiZOcclusionCuller;
import com.renderpulse.client.instancing.InstancedBerRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Triggers BER GPU VBO opaque/translucent passes, GPU instancing, and Hi-Z 2.0 compute dispatch
 * right after vanilla/Fabric BlockEntity rendering completes in LevelRenderer.renderLevel.
 */
@Mixin(LevelRenderer.class)
public abstract class FabricLevelStageMixin {

    @Inject(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE_STRING",
                    target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V",
                    args = "ldc=destroyProgress"
            )
    )
    private void renderpulse$onAfterBlockEntities(
            PoseStack poseStack,
            float partialTick,
            long finishNanoTime,
            boolean renderBlockOutline,
            Camera camera,
            GameRenderer gameRenderer,
            LightTexture lightTexture,
            Matrix4f projectionMatrix,
            CallbackInfo ci
    ) {
        if (com.renderpulse.client.RenderPassContext.isNestedOrPortalPass()) {
            return;
        }
        BerMeshCacheManager.onRenderLevelStageOpaque(camera, poseStack, projectionMatrix);
        InstancedBerRenderer.onRenderLevelStage(poseStack, projectionMatrix);
        HiZOcclusionCuller.onAfterBlockEntitiesStage();
    }

    @Inject(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE_STRING",
                    target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V",
                    args = "ldc=string"
            )
    )
    private void renderpulse$onAfterTranslucentBlocks(
            PoseStack poseStack,
            float partialTick,
            long finishNanoTime,
            boolean renderBlockOutline,
            Camera camera,
            GameRenderer gameRenderer,
            LightTexture lightTexture,
            Matrix4f projectionMatrix,
            CallbackInfo ci
    ) {
        if (com.renderpulse.client.RenderPassContext.isNestedOrPortalPass()) {
            return;
        }
        BerMeshCacheManager.onRenderLevelStageTranslucent(camera, poseStack, projectionMatrix);
    }
}
