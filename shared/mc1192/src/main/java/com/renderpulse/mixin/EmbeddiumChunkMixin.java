package com.renderpulse.mixin;

import com.renderpulse.client.FrameBudgetTracker;
import com.renderpulse.client.OculusCompat;
import com.renderpulse.client.RenderPulseProfiler;
import com.renderpulse.config.RenderPulseConfigData;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hooks Embeddium/Sodium RenderSectionManager on MC 1.19.2:
 * 1) Coalesces rapid non-urgent chunk rebuilds with tick-aware staggered flush.
 * 2) Skips duplicate Shadow-Pass performPendingUploads() bursts (Oculus shaders).
 */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager", remap = false)
public abstract class EmbeddiumChunkMixin {

    @Shadow
    public abstract void scheduleRebuild(int x, int y, int z, boolean important);

    @Unique
    private final Long2LongOpenHashMap renderpulse$lastRebuildMs = new Long2LongOpenHashMap();

    @Unique
    private final LongOpenHashSet renderpulse$deferred = new LongOpenHashSet();

    @Unique
    private boolean renderpulse$flushing = false;

    @Inject(method = "performPendingUploads()Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void renderpulse$onPerformPendingUploadsHead(CallbackInfoReturnable<Boolean> cir) {
        if (RenderPulseConfigData.masterEnabled
                && RenderPulseConfigData.enableChunkUploadPacing
                && OculusCompat.isRenderingShadows()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "updateChunks()V", at = @At("HEAD"), require = 0)
    private void renderpulse$onUpdateChunksHead(CallbackInfo ci) {
        if (renderpulse$deferred.isEmpty()) {
            return;
        }
        if (!FrameBudgetTracker.isCachedMasterEnabled()) {
            renderpulse$flushing = true;
            try {
                LongIterator it = renderpulse$deferred.iterator();
                while (it.hasNext()) {
                    long key = it.nextLong();
                    it.remove();
                    this.scheduleRebuild(SectionPos.x(key), SectionPos.y(key), SectionPos.z(key), false);
                }
            } finally {
                renderpulse$flushing = false;
            }
            return;
        }
        long nowMs = FrameBudgetTracker.getFrameNowMs();
        long windowMs = FrameBudgetTracker.getCachedCoalesceWindowMs();
        boolean constrained = FrameBudgetTracker.isHeavyFrame() || FrameBudgetTracker.hadClientTickThisFrame();
        long thresholdMs = constrained ? Math.max(windowMs * 3L, 250L) : windowMs;
        int budget = constrained ? 1 : 2;
        renderpulse$flushing = true;
        try {
            LongIterator it = renderpulse$deferred.iterator();
            while (it.hasNext() && budget > 0) {
                long key = it.nextLong();
                long lastMs = renderpulse$lastRebuildMs.get(key);
                if (nowMs - lastMs >= thresholdMs) {
                    it.remove();
                    renderpulse$lastRebuildMs.put(key, nowMs);
                    this.scheduleRebuild(SectionPos.x(key), SectionPos.y(key), SectionPos.z(key), false);
                    budget--;
                }
            }
        } finally {
            renderpulse$flushing = false;
        }
    }

    @Inject(method = "scheduleRebuild(IIIZ)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void renderpulse$onScheduleRebuild(int x, int y, int z, boolean important, CallbackInfo ci) {
        FrameBudgetTracker.markEmbeddiumPresent();
        if (important || renderpulse$flushing) {
            return;
        }
        if (!FrameBudgetTracker.isCachedMasterEnabled()
                || !FrameBudgetTracker.isCachedCoalesceEnabled()) {
            return;
        }
        if (com.renderpulse.client.ModCompatRules.isShipyardChunkCoords(x, z)
                || com.renderpulse.client.SableCompat.isInPlotGrid(net.minecraft.client.Minecraft.getInstance().level, x, z)) {
            return;
        }
        int windowMs = FrameBudgetTracker.getCachedCoalesceWindowMs();
        if (windowMs <= 0) {
            return;
        }

        long key = SectionPos.asLong(x, y, z);
        long nowMs = FrameBudgetTracker.getFrameNowMs();
        long lastMs = renderpulse$lastRebuildMs.get(key);
        if (lastMs != 0L && (nowMs - lastMs) < windowMs) {
            renderpulse$deferred.add(key);
            RenderPulseProfiler.recordChunkCoalesced();
            ci.cancel();
            return;
        }

        renderpulse$lastRebuildMs.put(key, nowMs);
        if (renderpulse$lastRebuildMs.size() > 4096) {
            renderpulse$lastRebuildMs.clear();
        }
    }
}
