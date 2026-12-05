package com.renderpulse.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.renderpulse.config.RenderPulseConfigData.PresetMode;
import com.renderpulse.config.RenderPulseConfigData.ProxyLodMode;
import com.renderpulse.config.RenderPulseConfigData.UpscaleMode;
import com.renderpulse.platform.RenderPulsePlatform;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Pure-Gson JSON config persistence used by Fabric targets (config/renderpulse-client.json).
 */
public final class RenderPulseConfigJson {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private RenderPulseConfigJson() {}

    public static void load() {
        Path file = getConfigPath();
        if (!Files.exists(file)) {
            save();
            return;
        }
        try {
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            Snapshot snap = GSON.fromJson(raw, Snapshot.class);
            if (snap != null) {
                snap.applyToData();
            }
        } catch (Throwable t) {
            RenderPulsePlatform.LOGGER.warn("Failed to load {}, keeping defaults: {}", file, t.getMessage());
        }
    }

    public static void save() {
        Path file = getConfigPath();
        try {
            Files.createDirectories(file.getParent());
            Snapshot snap = Snapshot.fromData();
            Files.writeString(file, GSON.toJson(snap), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            RenderPulsePlatform.LOGGER.warn("Failed to save {}: {}", file, t.getMessage());
        }
    }

    private static Path getConfigPath() {
        return RenderPulsePlatform.getGameDir().resolve("config").resolve("renderpulse-client.json");
    }

    private static final class Snapshot {
        boolean masterEnabled = true;
        PresetMode activePreset = PresetMode.BALANCED;
        boolean showProfilerHud = false;

        boolean enableBerLodCulling = true;
        double nearFullDetailDistance = 24.0;
        double pipeBerMaxDistance = 14.0;
        double detailBerMaxDistance = 32.0;
        double defaultBerMaxDistance = 48.0;
        double globalBerMaxDistance = 96.0;
        double minScreenSizePixels = 6.0;
        boolean enableGlobalBerFrustumCulling = true;
        boolean enableBerMeshCache = true;
        boolean enableGpuInstancing = true;
        boolean enableGpuHudCache = true;
        int hudCacheRefreshHz = 30;
        boolean enableGpuParticles = true;
        boolean enableGpuHiZOcclusion = true;
        boolean enableChunkHiZOcclusion = true;
        boolean enableLightColorCache = true;
        boolean enableShadowPassCulling = true;
        boolean enableShadowBerMeshCache = true;
        List<String> detailBerPrefixes = RenderPulseConfigData.DEFAULT_DETAIL_BER_PREFIXES;
        List<String> neverCullIds = RenderPulseConfigData.DEFAULT_NEVER_CULL_IDS;
        boolean keepNoModelBers = true;
        ProxyLodMode proxyLodMode = ProxyLodMode.OFF;
        List<String> proxyBoxPrefixes = RenderPulseConfigData.DEFAULT_PROXY_BOX_PREFIXES;

        boolean enableChunkRebuildCoalescing = true;
        int chunkCoalesceWindowMs = 80;
        boolean enableChunkUploadPacing = true;
        int maxChunkUploadsPerFrame = 16;
        int maxChunkUploadKBPerFrame = 1536;

        boolean enableParticleThinning = true;
        double particleFullDistance = 20.0;
        double particleMaxDistance = 56.0;
        int particleMaxPerCell = 4;

        boolean enableEntityLodCulling = true;
        boolean enableDenseEntityOptimization = true;
        int maxDropsPerCell = 3;
        int maxMobsPerCell = 10;
        double entityNearFullDistance = 20.0;
        double itemEntityMaxDistance = 28.0;
        double defaultEntityMaxDistance = 64.0;

        UpscaleMode upscaleMode = UpscaleMode.OFF;
        double upscaleSharpness = 0.50;

        static Snapshot fromData() {
            Snapshot s = new Snapshot();
            s.masterEnabled = RenderPulseConfigData.masterEnabled;
            s.activePreset = RenderPulseConfigData.activePreset;
            s.showProfilerHud = RenderPulseConfigData.showProfilerHud;
            s.enableBerLodCulling = RenderPulseConfigData.enableBerLodCulling;
            s.nearFullDetailDistance = RenderPulseConfigData.nearFullDetailDistance;
            s.pipeBerMaxDistance = RenderPulseConfigData.pipeBerMaxDistance;
            s.detailBerMaxDistance = RenderPulseConfigData.detailBerMaxDistance;
            s.defaultBerMaxDistance = RenderPulseConfigData.defaultBerMaxDistance;
            s.globalBerMaxDistance = RenderPulseConfigData.globalBerMaxDistance;
            s.minScreenSizePixels = RenderPulseConfigData.minScreenSizePixels;
            s.enableGlobalBerFrustumCulling = RenderPulseConfigData.enableGlobalBerFrustumCulling;
            s.enableBerMeshCache = RenderPulseConfigData.enableBerMeshCache;
            s.enableGpuInstancing = RenderPulseConfigData.enableGpuInstancing;
            s.enableGpuHudCache = RenderPulseConfigData.enableGpuHudCache;
            s.hudCacheRefreshHz = RenderPulseConfigData.hudCacheRefreshHz;
            s.enableGpuParticles = RenderPulseConfigData.enableGpuParticles;
            s.enableGpuHiZOcclusion = RenderPulseConfigData.enableGpuHiZOcclusion;
            s.enableChunkHiZOcclusion = RenderPulseConfigData.enableChunkHiZOcclusion;
            s.enableLightColorCache = RenderPulseConfigData.enableLightColorCache;
            s.enableShadowPassCulling = RenderPulseConfigData.enableShadowPassCulling;
            s.enableShadowBerMeshCache = RenderPulseConfigData.enableShadowBerMeshCache;
            s.detailBerPrefixes = RenderPulseConfigData.detailBerPrefixes;
            s.neverCullIds = RenderPulseConfigData.neverCullIds;
            s.keepNoModelBers = RenderPulseConfigData.keepNoModelBers;
            s.proxyLodMode = RenderPulseConfigData.proxyLodMode;
            s.proxyBoxPrefixes = RenderPulseConfigData.proxyBoxPrefixes;
            s.enableChunkRebuildCoalescing = RenderPulseConfigData.enableChunkRebuildCoalescing;
            s.chunkCoalesceWindowMs = RenderPulseConfigData.chunkCoalesceWindowMs;
            s.enableChunkUploadPacing = RenderPulseConfigData.enableChunkUploadPacing;
            s.maxChunkUploadsPerFrame = RenderPulseConfigData.maxChunkUploadsPerFrame;
            s.maxChunkUploadKBPerFrame = RenderPulseConfigData.maxChunkUploadKBPerFrame;
            s.enableParticleThinning = RenderPulseConfigData.enableParticleThinning;
            s.particleFullDistance = RenderPulseConfigData.particleFullDistance;
            s.particleMaxDistance = RenderPulseConfigData.particleMaxDistance;
            s.particleMaxPerCell = RenderPulseConfigData.particleMaxPerCell;
            s.enableEntityLodCulling = RenderPulseConfigData.enableEntityLodCulling;
            s.enableDenseEntityOptimization = RenderPulseConfigData.enableDenseEntityOptimization;
            s.maxDropsPerCell = RenderPulseConfigData.maxDropsPerCell;
            s.maxMobsPerCell = RenderPulseConfigData.maxMobsPerCell;
            s.entityNearFullDistance = RenderPulseConfigData.entityNearFullDistance;
            s.itemEntityMaxDistance = RenderPulseConfigData.itemEntityMaxDistance;
            s.defaultEntityMaxDistance = RenderPulseConfigData.defaultEntityMaxDistance;
            s.upscaleMode = RenderPulseConfigData.upscaleMode;
            s.upscaleSharpness = RenderPulseConfigData.upscaleSharpness;
            return s;
        }

        void applyToData() {
            PresetMode resolvedPreset = activePreset != null ? activePreset : PresetMode.BALANCED;
            boolean resolvedMaster = masterEnabled;
            if (!resolvedMaster) {
                resolvedPreset = PresetMode.OFF;
            } else if (resolvedPreset == PresetMode.OFF) {
                resolvedMaster = false;
            }
            RenderPulseConfigData.masterEnabled = resolvedMaster;
            RenderPulseConfigData.activePreset = resolvedPreset;
            RenderPulseConfigData.showProfilerHud = showProfilerHud;
            RenderPulseConfigData.enableBerLodCulling = enableBerLodCulling;
            RenderPulseConfigData.nearFullDetailDistance = clamp(nearFullDetailDistance, 4.0, 128.0);
            RenderPulseConfigData.pipeBerMaxDistance = clamp(pipeBerMaxDistance, 4.0, 48.0);
            RenderPulseConfigData.detailBerMaxDistance = clamp(detailBerMaxDistance, 8.0, 128.0);
            RenderPulseConfigData.defaultBerMaxDistance = clamp(defaultBerMaxDistance, 12.0, 160.0);
            RenderPulseConfigData.globalBerMaxDistance = clamp(globalBerMaxDistance, 24.0, 256.0);
            RenderPulseConfigData.minScreenSizePixels = clamp(minScreenSizePixels, 0.0, 64.0);
            RenderPulseConfigData.enableGlobalBerFrustumCulling = enableGlobalBerFrustumCulling;
            RenderPulseConfigData.enableBerMeshCache = enableBerMeshCache;
            RenderPulseConfigData.enableGpuInstancing = enableGpuInstancing;
            RenderPulseConfigData.enableGpuHudCache = enableGpuHudCache;
            RenderPulseConfigData.hudCacheRefreshHz = clampInt(hudCacheRefreshHz, 10, 60);
            RenderPulseConfigData.enableGpuParticles = enableGpuParticles;
            RenderPulseConfigData.enableGpuHiZOcclusion = enableGpuHiZOcclusion;
            RenderPulseConfigData.enableChunkHiZOcclusion = enableChunkHiZOcclusion;
            RenderPulseConfigData.enableLightColorCache = enableLightColorCache;
            RenderPulseConfigData.enableShadowPassCulling = enableShadowPassCulling;
            RenderPulseConfigData.enableShadowBerMeshCache = enableShadowBerMeshCache;
            if (detailBerPrefixes != null) RenderPulseConfigData.detailBerPrefixes = safeCopyList(detailBerPrefixes);
            if (neverCullIds != null) RenderPulseConfigData.neverCullIds = safeCopyList(neverCullIds);
            RenderPulseConfigData.keepNoModelBers = keepNoModelBers;
            RenderPulseConfigData.proxyLodMode = proxyLodMode != null ? proxyLodMode : ProxyLodMode.OFF;
            if (proxyBoxPrefixes != null) RenderPulseConfigData.proxyBoxPrefixes = safeCopyList(proxyBoxPrefixes);
            RenderPulseConfigData.enableChunkRebuildCoalescing = enableChunkRebuildCoalescing;
            RenderPulseConfigData.chunkCoalesceWindowMs = clampInt(chunkCoalesceWindowMs, 0, 500);
            RenderPulseConfigData.enableChunkUploadPacing = enableChunkUploadPacing;
            RenderPulseConfigData.maxChunkUploadsPerFrame = clampInt(maxChunkUploadsPerFrame, 2, 64);
            RenderPulseConfigData.maxChunkUploadKBPerFrame = clampInt(maxChunkUploadKBPerFrame, 256, 8192);
            RenderPulseConfigData.enableParticleThinning = enableParticleThinning;
            RenderPulseConfigData.particleFullDistance = clamp(particleFullDistance, 4.0, 96.0);
            RenderPulseConfigData.particleMaxDistance = clamp(particleMaxDistance, 16.0, 160.0);
            RenderPulseConfigData.particleMaxPerCell = clampInt(particleMaxPerCell, 1, 32);
            RenderPulseConfigData.enableEntityLodCulling = enableEntityLodCulling;
            RenderPulseConfigData.enableDenseEntityOptimization = enableDenseEntityOptimization;
            RenderPulseConfigData.maxDropsPerCell = clampInt(maxDropsPerCell, 1, 16);
            RenderPulseConfigData.maxMobsPerCell = clampInt(maxMobsPerCell, 2, 64);
            RenderPulseConfigData.entityNearFullDistance = clamp(entityNearFullDistance, 4.0, 96.0);
            RenderPulseConfigData.itemEntityMaxDistance = clamp(itemEntityMaxDistance, 8.0, 96.0);
            RenderPulseConfigData.defaultEntityMaxDistance = clamp(defaultEntityMaxDistance, 16.0, 160.0);
            RenderPulseConfigData.upscaleMode = upscaleMode != null ? upscaleMode : UpscaleMode.OFF;
            RenderPulseConfigData.upscaleSharpness = clamp(upscaleSharpness, 0.0, 1.0);
        }

        private static List<String> safeCopyList(List<String> src) {
            return src.stream().filter(java.util.Objects::nonNull).toList();
        }

        private static double clamp(double v, double lo, double hi) {
            return Double.isFinite(v) ? Math.max(lo, Math.min(hi, v)) : lo;
        }

        private static int clampInt(int v, int lo, int hi) {
            return Math.max(lo, Math.min(hi, v));
        }
    }
}
