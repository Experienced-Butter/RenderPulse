package com.renderpulse.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.renderpulse.platform.RenderPulsePlatform;
import com.renderpulse.client.bercache.BerMeshCacheManager;
import com.renderpulse.client.bercache.ShadowBerCacheBridge;
import com.renderpulse.client.hiz.HiZOcclusionCuller;
import com.renderpulse.client.hud.GpuHudCache;
import com.renderpulse.client.instancing.InstancedBerRenderer;
import com.renderpulse.client.upscale.WorldUpscaler;
import com.renderpulse.config.RenderPulseConfigData;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Automated A/B/C in-game benchmark runner (/renderpulse bench).
 * Cycles through OFF (vanilla), BALANCED, and ULTRA presets at the exact same viewpoint,
 * collecting per-frame frametimes (Avg FPS, 1% Low, BER ms) and writing JSON + CSV reports.
 */
public final class RenderPulseBenchmark {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static boolean running = false;
    private static int phaseDurationSec = 6;
    private static int phaseIndex = 0;
    private static long phaseStartNs = 0L;
    private static long lastFrameNs = 0L;
    private static RenderPulseConfigData.Snapshot previousSnapshot = null;

    private static final RenderPulseConfigData.PresetMode[] PHASES = {
            RenderPulseConfigData.PresetMode.OFF,
            RenderPulseConfigData.PresetMode.BALANCED,
            RenderPulseConfigData.PresetMode.ULTRA
    };

    private static final List<Double> frameTimesMs = new ArrayList<>(2048);
    private static final List<Map<String, Object>> phaseResults = new ArrayList<>();

    static {
        RenderPulseProfiler.setFrameEndHook(RenderPulseBenchmark::onFrameEnd);
    }

    private RenderPulseBenchmark() {}

    public static boolean isRunning() {
        return running;
    }

    public static void onLoggingOut() {
        if (!running) return;
        running = false;
        RenderPulseProfiler.setBenchmarkRunning(false);
        RenderPulseConfigData.restoreSnapshot(previousSnapshot);
        previousSnapshot = null;
        frameTimesMs.clear();
        phaseResults.clear();
        BerCullingHelper.invalidateCache();
        GpuHudCache.invalidate();
        HiZOcclusionCuller.invalidateDepthCache();
    }

    public static void start(int secondsPerPhase) {
        if (running) {
            sendChat("§cBenchmark is already running!");
            return;
        }
        phaseDurationSec = Math.max(3, Math.min(30, secondsPerPhase));
        previousSnapshot = RenderPulseConfigData.captureSnapshot();

        phaseResults.clear();
        frameTimesMs.clear();
        phaseIndex = 0;
        running = true;
        RenderPulseProfiler.setBenchmarkRunning(true);

        applyPhase(PHASES[0]);
        sendChat(String.format(Locale.ROOT,
                "§b[RenderPulse] §eBenchmark started! (%ds x 3 phases: OFF -> BALANCED -> ULTRA). Keep camera still!",
                phaseDurationSec));
    }

    private static final long WARMUP_DURATION_NS = 1_500_000_000L;
    private static long warmupEndNs = 0L;

    private static void applyPhase(RenderPulseConfigData.PresetMode mode) {
        RenderPulseConfigData.applyPreset(mode, false);
        BerCullingHelper.invalidateCache();
        GpuHudCache.invalidate();
        HiZOcclusionCuller.invalidateDepthCache();
        if (mode == RenderPulseConfigData.PresetMode.OFF) {
            BerMeshCacheManager.invalidateAll();
        }
        frameTimesMs.clear();
        long now = System.nanoTime();
        warmupEndNs = now + WARMUP_DURATION_NS;
        phaseStartNs = warmupEndNs;
        lastFrameNs = now;
    }

    public static void onFrameEnd() {
        if (!running) return;

        long now = System.nanoTime();
        double dtMs = (now - lastFrameNs) / 1_000_000.0;
        lastFrameNs = now;

        if (now < warmupEndNs) {
            return;
        }
        if (dtMs > 0.1 && dtMs < 2000.0) {
            frameTimesMs.add(dtMs);
        }

        double elapsedSec = (now - phaseStartNs) / 1_000_000_000.0;
        if (elapsedSec >= phaseDurationSec) {
            finalizePhase(PHASES[phaseIndex]);
            phaseIndex++;
            if (phaseIndex >= PHASES.length) {
                finishAll();
            } else {
                applyPhase(PHASES[phaseIndex]);
                sendChat("§b[RenderPulse] §fPhase " + (phaseIndex + 1) + "/3: §e" + PHASES[phaseIndex].name());
            }
        }
    }

    private static void finalizePhase(RenderPulseConfigData.PresetMode mode) {
        double[] valid = frameTimesMs.stream()
                .filter(v -> v > 0.0)
                .mapToDouble(Double::doubleValue)
                .toArray();

        if (valid.length == 0) return;

        double sumMs = 0.0;
        for (double v : valid) sumMs += v;
        double avgMs = sumMs / valid.length;
        double avgFps = 1000.0 / avgMs;

        double[] sortedDesc = Arrays.copyOf(valid, valid.length);
        Arrays.sort(sortedDesc);
        // Worst 1% (highest frametimes are at the end of sortedDesc)
        int onePercentCount = Math.max(1, (int) Math.ceil(sortedDesc.length * 0.01));
        double worstSum = 0.0;
        for (int i = sortedDesc.length - onePercentCount; i < sortedDesc.length; i++) {
            worstSum += sortedDesc[i];
        }
        double onePercentLowFps = 1000.0 / (worstSum / onePercentCount);
        double p99Ms = sortedDesc[Math.min(sortedDesc.length - 1, (int) (sortedDesc.length * 0.99))];

        Map<String, Object> record = new LinkedHashMap<>();
        record.put("preset", mode.name());
        record.put("frames", valid.length);
        record.put("avg_fps", round2(avgFps));
        record.put("one_percent_low_fps", round2(onePercentLowFps));
        record.put("avg_frametime_ms", round2(avgMs));
        record.put("p99_frametime_ms", round2(p99Ms));
        record.put("ber_ms_per_frame", round2(RenderPulseProfiler.getBerTotalMsPerFrame()));
        record.put("ber_drawn_per_frame", RenderPulseProfiler.getBerRenderedPerFrame());
        record.put("ber_culled_per_frame", RenderPulseProfiler.getBerCulledPerFrame());
        record.put("ber_vbo_cached_hits", BerMeshCacheManager.getLastCachedHits());
        record.put("ber_vbo_draw_calls", BerMeshCacheManager.getLastDrawCalls());
        record.put("ber_vbo_sections_drawn", BerMeshCacheManager.getLastSectionsDrawn());
        record.put("ber_vbo_animated_count", BerMeshCacheManager.getLastAnimatedCount());
        record.put("shadow_pass_ms", round2(ShadowBerCacheBridge.getLastShadowTotalMs()));
        record.put("shadow_ber_ms", round2(ShadowBerCacheBridge.getLastShadowBerMs()));
        record.put("shadow_vbo_cached_hits", ShadowBerCacheBridge.getLastShadowCachedHits());
        record.put("shadow_vbo_draw_calls", ShadowBerCacheBridge.getLastShadowDrawCalls());
        record.put("ber_instanced_per_frame", InstancedBerRenderer.getLastInstancedCount());
        record.put("instanced_draw_calls", InstancedBerRenderer.getLastBatchCount());
        record.put("hiz_culled_per_frame", HiZOcclusionCuller.getLastCulledCount());
        record.put("hiz_tested_per_frame", HiZOcclusionCuller.getLastTestedCount());
        record.put("hiz_chunks_culled", HiZOcclusionCuller.getLastChunkCulledCount());
        record.put("hiz_chunks_tested", HiZOcclusionCuller.getLastChunkTestedCount());
        record.put("hud_cache_skip_pct", mode == RenderPulseConfigData.PresetMode.OFF ? 0 : GpuHudCache.getSkipPercent());
        record.put("entity_ms_per_frame", round2(RenderPulseProfiler.getEntityTotalMsPerFrame()));
        record.put("entities_drawn_per_frame", RenderPulseProfiler.getEntitiesRenderedPerFrame());
        record.put("entities_culled_per_frame", RenderPulseProfiler.getEntitiesCulledPerFrame());
        record.put("entities_dense_thinned", RenderPulseProfiler.getDenseEntitiesThinnedPerFrame());
        record.put("entity_blob_shadows_skipped", RenderPulseProfiler.getEntityShadowsSkippedPerFrame());
        record.put("chunks_coalesced_per_sec", RenderPulseProfiler.getChunksCoalescedPerSec());
        record.put("chunks_paced_per_sec", RenderPulseProfiler.getChunksPacedPerSec());
        record.put("particles_thinned_per_sec", RenderPulseProfiler.getParticlesThinnedPerSec());
        boolean upscaleOn = mode != RenderPulseConfigData.PresetMode.OFF && WorldUpscaler.isActive();
        record.put("upscale_mode", mode == RenderPulseConfigData.PresetMode.OFF ? "OFF" : RenderPulseConfigData.upscaleMode.name());
        record.put("render_resolution", upscaleOn ? (WorldUpscaler.getRenderWidth() + "x" + WorldUpscaler.getRenderHeight()) : "native");
        record.put("native_resolution", WorldUpscaler.getNativeWidth() > 0 ? (WorldUpscaler.getNativeWidth() + "x" + WorldUpscaler.getNativeHeight()) : "unknown");
        record.put("top_bers", RenderPulseProfiler.getTopBers());
        record.put("top_entities", RenderPulseProfiler.getTopEntities());
        phaseResults.add(record);

        String shadowTag = OculusCompat.isShaderPackInUse()
                ? String.format(Locale.ROOT, " §7| §fShd: §e%.2fms §7(%d/%d)",
                        ShadowBerCacheBridge.getLastShadowTotalMs(),
                        ShadowBerCacheBridge.getLastShadowCachedHits(),
                        ShadowBerCacheBridge.getLastShadowDrawCalls())
                : "";
        sendChat(String.format(Locale.ROOT,
                "§b[RenderPulse] §7%s -> §fAvg: §a%.1f FPS §7| §f1%% Low: §e%.1f FPS §7| §fVBO: §b%d/%d §7| §fBER: §e%.2f ms §7| §fHi-Z: §a%d/%d §7+Chk:§a%d/%d §7| §fEnt: §f%d §7(§e%.2fms§7)%s",
                mode.name(), avgFps, onePercentLowFps,
                BerMeshCacheManager.getLastCachedHits(), BerMeshCacheManager.getLastDrawCalls(),
                RenderPulseProfiler.getBerTotalMsPerFrame(),
                HiZOcclusionCuller.getLastCulledCount(), HiZOcclusionCuller.getLastTestedCount(),
                HiZOcclusionCuller.getLastChunkCulledCount(), HiZOcclusionCuller.getLastChunkTestedCount(),
                RenderPulseProfiler.getEntitiesRenderedPerFrame(),
                RenderPulseProfiler.getEntityTotalMsPerFrame(),
                shadowTag));
    }

    private static void finishAll() {
        running = false;
        RenderPulseProfiler.setBenchmarkRunning(false);
        RenderPulseConfigData.restoreSnapshot(previousSnapshot);
        previousSnapshot = null;
        BerCullingHelper.invalidateCache();
        GpuHudCache.invalidate();
        HiZOcclusionCuller.invalidateDepthCache();
        if (!RenderPulseConfigData.masterEnabled || !RenderPulseConfigData.enableBerMeshCache) {
            BerMeshCacheManager.invalidateAll();
        }

        Minecraft mc = Minecraft.getInstance();
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("timestamp", LocalDateTime.now().toString());
        if (mc.player != null) {
            report.put("player_pos", List.of(
                    round2(mc.player.getX()), round2(mc.player.getY()), round2(mc.player.getZ())));
            report.put("dimension", mc.player.level().dimension().location().toString());
        }
        report.put("shader_pack_active", OculusCompat.isShaderPackInUse());
        report.put("upscale_mode", RenderPulseConfigData.upscaleMode.name());
        report.put("upscale_sharpness", round2(RenderPulseConfigData.upscaleSharpness));
        report.put("phase_duration_sec", phaseDurationSec);
        report.put("results", phaseResults);

        try {
            Path dir = RenderPulsePlatform.getGameDir().resolve("renderpulse-benchmarks");
            Files.createDirectories(dir);
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            Path jsonFile = dir.resolve("bench_" + stamp + ".json");
            Files.writeString(jsonFile, GSON.toJson(report), StandardCharsets.UTF_8);

            sendChat("§b[RenderPulse] §aBenchmark complete! Saved to: §frenderpulse-benchmarks/" + jsonFile.getFileName());
        } catch (IOException e) {
            RenderPulsePlatform.LOGGER.error("Failed to save RenderPulse benchmark report", e);
            sendChat("§c[RenderPulse] Failed to save benchmark file: " + e.getMessage());
        }
    }

    private static double round2(double val) {
        return Math.round(val * 100.0) / 100.0;
    }

    private static void sendChat(String msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendSystemMessage(Component.literal(msg));
        }
    }
}
