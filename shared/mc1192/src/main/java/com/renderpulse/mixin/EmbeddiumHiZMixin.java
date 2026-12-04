package com.renderpulse.mixin;

import com.renderpulse.client.hiz.HiZOcclusionCuller;
import com.renderpulse.platform.RenderPulsePlatform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * Extends Hi-Z 2.0 GPU occlusion culling to 16x16x16 Embeddium/Rubidium RenderSections (MC 1.19.2)
 * inside RegionChunkRenderer.buildDrawBatches without touching Oculus shadow passes.
 */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.RegionChunkRenderer", remap = false)
public abstract class EmbeddiumHiZMixin {

    @Unique
    private static volatile boolean renderpulse$handlesInit = false;
    @Unique
    private static volatile boolean renderpulse$handlesFailed = false;
    @Unique
    private static volatile MethodHandle renderpulse$getChunkX = null;
    @Unique
    private static volatile MethodHandle renderpulse$getChunkY = null;
    @Unique
    private static volatile MethodHandle renderpulse$getChunkZ = null;

    @ModifyVariable(
            method = "buildDrawBatches(Ljava/util/List;Lme/jellysquid/mods/sodium/client/render/chunk/passes/BlockRenderPass;Lme/jellysquid/mods/sodium/client/render/chunk/ChunkCameraContext;)Z",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0,
            require = 0
    )
    private List<Object> renderpulse$filterOccludedSections(List<Object> sections) {
        if (sections == null || sections.isEmpty() || renderpulse$handlesFailed || !HiZOcclusionCuller.isChunkHiZActive()) {
            return sections;
        }
        try {
            if (!renderpulse$handlesInit) {
                renderpulse$initSectionHandles(sections.get(0));
            }
            ArrayList<Object> filtered = null;
            int n = sections.size();
            for (int i = 0; i < n; i++) {
                Object sec = sections.get(i);
                int cx = (int) renderpulse$getChunkX.invoke(sec);
                int cy = (int) renderpulse$getChunkY.invoke(sec);
                int cz = (int) renderpulse$getChunkZ.invoke(sec);
                boolean culled = HiZOcclusionCuller.testAndSubmitChunkSection(cx, cy, cz);
                if (culled) {
                    if (filtered == null) {
                        filtered = new ArrayList<>(n - 1);
                        for (int j = 0; j < i; j++) {
                            filtered.add(sections.get(j));
                        }
                    }
                } else if (filtered != null) {
                    filtered.add(sec);
                }
            }
            return filtered != null ? filtered : sections;
        } catch (Throwable t) {
            RenderPulsePlatform.LOGGER.warn("Embeddium 1.19.2 Chunk Hi-Z fallback: {}", t.getMessage());
            renderpulse$handlesFailed = true;
            return sections;
        }
    }

    @Unique
    private static void renderpulse$initSectionHandles(Object sampleSection) throws Throwable {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        Class<?> cls = sampleSection.getClass();
        renderpulse$getChunkX = lookup.unreflect(cls.getMethod("getChunkX"));
        renderpulse$getChunkY = lookup.unreflect(cls.getMethod("getChunkY"));
        renderpulse$getChunkZ = lookup.unreflect(cls.getMethod("getChunkZ"));
        renderpulse$handlesInit = true;
    }
}
