package com.renderpulse.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.renderpulse.config.RenderPulseConfigData;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;

/**
 * Per-tick render-thread spatial cache for LevelRenderer.getLightColor(level, pos).
 * Thread-safe (render-thread only).
 */
public final class LightColorCache {

    private static final Long2IntOpenHashMap CACHE = new Long2IntOpenHashMap(4096);
    private static boolean querying = false;
    private static Object lastLevel = null;

    static {
        CACHE.defaultReturnValue(Integer.MIN_VALUE);
    }

    private LightColorCache() {}

    public static void clearOnTick() {
        if (!CACHE.isEmpty() && RenderSystem.isOnRenderThread()) {
            CACHE.clear();
        }
    }

    public static void clear() {
        RenderSystem.recordRenderCall(() -> {
            CACHE.clear();
            lastLevel = null;
        });
    }

    public static int getOrBypass(BlockAndTintGetter level, BlockPos pos) {
        if (querying || !RenderSystem.isOnRenderThread()) {
            return Integer.MIN_VALUE;
        }
        if (!RenderPulseConfigData.masterEnabled
                || !RenderPulseConfigData.enableLightColorCache) {
            return Integer.MIN_VALUE;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || level != mc.level) {
            return Integer.MIN_VALUE;
        }
        if (mc.level != lastLevel) {
            CACHE.clear();
            lastLevel = mc.level;
        }
        if (ModCompatRules.isShipyardBlockCoords(pos.getX(), pos.getZ())) {
            return Integer.MIN_VALUE;
        }

        long key = pos.asLong();
        int hit = CACHE.get(key);
        if (hit != Integer.MIN_VALUE) {
            return hit;
        }

        querying = true;
        int computed;
        try {
            computed = LevelRenderer.getLightColor(level, pos);
        } finally {
            querying = false;
        }
        if (CACHE.size() > 16384) {
            CACHE.clear();
        }
        CACHE.put(key, computed);
        return computed;
    }
}
