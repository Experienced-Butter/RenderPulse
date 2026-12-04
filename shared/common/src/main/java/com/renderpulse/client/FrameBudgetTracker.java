package com.renderpulse.client;

import com.renderpulse.config.RenderPulseConfigData;

/**
 * Lightweight zero-allocation per-frame work coordinator and config/clock cache.
 * Tracks client tick duration alongside render duration so heavy maintenance work
 * (4ms HUD captures, BER audits, chunk queue flushes) automatically staggers onto
 * tick-free frames, flattening P99 frametimes and lifting 1% Low FPS.
 */
public final class FrameBudgetTracker {

    private static long frameStartNs = System.nanoTime();
    private static long frameNowMs = System.currentTimeMillis();
    private static int uploadBytesThisFrame = 0;
    private static double uploadMsThisFrame = 0.0;
    private static boolean heavyFrame = false;

    private static long tickStartNs = 0L;
    private static double pendingTickMs = 0.0;
    private static boolean pendingTickRan = false;
    private static double tickMsThisFrame = 0.0;
    private static boolean hadClientTickThisFrame = false;

    private static boolean cachedMasterEnabled = true;
    private static boolean cachedCoalesceEnabled = true;
    private static int cachedCoalesceWindowMs = 80;
    private static boolean embeddiumPresent = false;

    private FrameBudgetTracker() {}

    public static void onClientTickStart() {
        tickStartNs = System.nanoTime();
    }

    public static void onClientTickEnd() {
        if (tickStartNs != 0L) {
            pendingTickMs += (System.nanoTime() - tickStartNs) / 1_000_000.0;
            pendingTickRan = true;
            tickStartNs = 0L;
        }
    }

    public static void onFrameStart() {
        frameStartNs = System.nanoTime();
        frameNowMs = System.currentTimeMillis();
        tickMsThisFrame = pendingTickMs;
        hadClientTickThisFrame = pendingTickRan;
        pendingTickMs = 0.0;
        pendingTickRan = false;

        uploadBytesThisFrame = 0;
        uploadMsThisFrame = 0.0;
        heavyFrame = (tickMsThisFrame >= 2.5);

        cachedMasterEnabled = RenderPulseConfigData.masterEnabled;
        cachedCoalesceEnabled = RenderPulseConfigData.enableChunkRebuildCoalescing;
        cachedCoalesceWindowMs = RenderPulseConfigData.chunkCoalesceWindowMs;
    }

    public static void recordChunkUpload(int bytes, double elapsedMs) {
        if (bytes > 0) {
            uploadBytesThisFrame += bytes;
        }
        if (elapsedMs > 0.0) {
            uploadMsThisFrame += elapsedMs;
        }
        if (uploadBytesThisFrame >= 2_048_000 || uploadMsThisFrame >= 2.5) {
            heavyFrame = true;
        }
    }

    public static boolean hadClientTickThisFrame() {
        return hadClientTickThisFrame;
    }

    public static double getClientTickMsThisFrame() {
        return tickMsThisFrame;
    }

    public static double getElapsedMs() {
        return (System.nanoTime() - frameStartNs) / 1_000_000.0;
    }

    public static double getTotalFrameMs() {
        return tickMsThisFrame + getElapsedMs();
    }

    public static long getFrameNowMs() {
        return frameNowMs;
    }

    public static boolean isCachedMasterEnabled() {
        return cachedMasterEnabled;
    }

    public static boolean isCachedCoalesceEnabled() {
        return cachedCoalesceEnabled;
    }

    public static int getCachedCoalesceWindowMs() {
        return cachedCoalesceWindowMs;
    }

    public static void markEmbeddiumPresent() {
        embeddiumPresent = true;
    }

    public static boolean isEmbeddiumPresent() {
        return embeddiumPresent;
    }

    public static boolean isHeavyFrame() {
        return heavyFrame;
    }

    public static boolean shouldDeferIdleWork(double frameBudgetMs) {
        if (heavyFrame) {
            return true;
        }
        return getTotalFrameMs() >= frameBudgetMs;
    }
}
