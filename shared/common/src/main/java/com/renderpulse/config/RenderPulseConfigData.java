package com.renderpulse.config;

import com.renderpulse.platform.RenderPulsePlatform;

import java.util.List;

/**
 * Unified, loader-agnostic runtime configuration store for RenderPulse v3.0.
 * Zero dependency on Forge/NeoForge config classes so Fabric, Forge, and NeoForge
 * all share the exact same optimization logic, presets, and defaults.
 */
public final class RenderPulseConfigData {

    private RenderPulseConfigData() {}

    public enum PresetMode {
        BALANCED,
        ULTRA,
        OFF
    }

    public enum ProxyLodMode {
        OFF,
        TEXTURED,
        FLAT
    }

    public enum UpscaleMode {
        OFF(1.0f, 100),
        QUALITY_85(0.85f, 85),
        BALANCED_75(0.75f, 75),
        PERFORMANCE_67(0.67f, 67);

        private final float scale;
        private final int percent;

        UpscaleMode(float scale, int percent) {
            this.scale = scale;
            this.percent = percent;
        }

        public float getScale() {
            return scale;
        }

        public int getPercent() {
            return percent;
        }

        public UpscaleMode next() {
            return switch (this) {
                case OFF -> QUALITY_85;
                case QUALITY_85 -> BALANCED_75;
                case BALANCED_75 -> PERFORMANCE_67;
                case PERFORMANCE_67 -> OFF;
            };
        }
    }

    public static final List<String> DEFAULT_DETAIL_BER_PREFIXES = List.of(
            "minecraft:chest",
            "minecraft:trapped_chest",
            "minecraft:ender_chest",
            "minecraft:sign",
            "minecraft:hanging_sign",
            "minecraft:mob_spawner",
            "minecraft:campfire",
            "minecraft:bed",
            "minecraft:skull",
            "minecraft:enchanting_table",
            "lootr:",
            "expatternprovider:ex_inscriber",
            "ae2:cable_bus",
            "ae2:sky_stone_chest",
            "mekanism:elite_logistical_transporter",
            "mekanism:ultimate_logistical_transporter",
            "mekanism:basic_logistical_transporter",
            "mekanism:advanced_logistical_transporter",
            "mekanism:basic_universal_cable",
            "mekanism:advanced_universal_cable",
            "mekanism:elite_universal_cable",
            "mekanism:ultimate_universal_cable",
            "mekanism:basic_pressurized_tube",
            "mekanism:advanced_pressurized_tube",
            "mekanism:elite_pressurized_tube",
            "mekanism:ultimate_pressurized_tube",
            "mekanism:basic_mechanical_pipe",
            "mekanism:advanced_mechanical_pipe",
            "mekanism:elite_mechanical_pipe",
            "mekanism:ultimate_mechanical_pipe",
            "mekanism:basic_thermodynamic_conductor",
            "mekanism:advanced_thermodynamic_conductor",
            "mekanism:elite_thermodynamic_conductor",
            "mekanism:ultimate_thermodynamic_conductor",
            "pipez:",
            "laserio:",
            "enderio:",
            "xnet:",
            "modularrouters:",
            "integrateddynamics:",
            "thermal:",
            "refinedstorage:",
            "sophisticatedstorage:",
            "sophisticatedbackpacks:",
            "ironchest:",
            "immersiveengineering:",
            "industrialforegoing:",
            "pneumaticcraft:",
            "powah:",
            "gtceu:",
            "botania:",
            "ars_nouveau:",
            "mysticalagriculture:",
            "exdeorum:",
            "exnihilosequentia:",
            "fluxnetworks:",
            "xycraft:",
            "draconicevolution:io_crystal",
            "create:mechanical_crafter",
            "create:belt",
            "create:funnel",
            "create:chute",
            "functionalstorage:",
            "storagedrawers:"
    );

    public static final List<String> DEFAULT_NEVER_CULL_IDS = List.of(
            "minecraft:beacon",
            "create:contraption"
    );

    public static final List<String> DEFAULT_PROXY_BOX_PREFIXES = List.of(
            "minecraft:chest",
            "minecraft:trapped_chest",
            "minecraft:ender_chest",
            "minecraft:shulker_box",
            "minecraft:bed",
            "minecraft:skull",
            "minecraft:banner",
            "minecraft:bell",
            "minecraft:conduit",
            "minecraft:decorated_pot",
            "minecraft:mob_spawner",
            "lootr:",
            "ironchest:",
            "sophisticatedstorage:",
            "draconicevolution:io_crystal"
    );

    // General
    public static boolean masterEnabled = true;
    public static PresetMode activePreset = PresetMode.BALANCED;
    public static boolean showProfilerHud = false;

    // BlockEntity LOD, Cache, GPU Acceleration & Hi-Z 2.0
    public static boolean enableBerLodCulling = true;
    public static double nearFullDetailDistance = 24.0;
    public static double pipeBerMaxDistance = 14.0;
    public static double detailBerMaxDistance = 32.0;
    public static double defaultBerMaxDistance = 48.0;
    public static double globalBerMaxDistance = 96.0;
    public static double minScreenSizePixels = 6.0;
    public static boolean enableGlobalBerFrustumCulling = true;
    public static boolean enableBerMeshCache = true;
    public static boolean enableGpuInstancing = true;
    public static boolean enableGpuHudCache = true;
    public static int hudCacheRefreshHz = 30;
    public static boolean enableGpuParticles = true;
    public static boolean enableGpuHiZOcclusion = true;
    public static boolean enableChunkHiZOcclusion = true;
    public static boolean enableLightColorCache = true;
    public static boolean enableShadowPassCulling = true;
    public static boolean enableShadowBerMeshCache = true;

    public static List<String> detailBerPrefixes = List.copyOf(DEFAULT_DETAIL_BER_PREFIXES);
    public static List<String> neverCullIds = List.copyOf(DEFAULT_NEVER_CULL_IDS);
    public static boolean keepNoModelBers = true;
    public static ProxyLodMode proxyLodMode = ProxyLodMode.OFF;
    public static List<String> proxyBoxPrefixes = List.copyOf(DEFAULT_PROXY_BOX_PREFIXES);

    // Chunk Coalescing & Pacing
    public static boolean enableChunkRebuildCoalescing = true;
    public static int chunkCoalesceWindowMs = 80;
    public static boolean enableChunkUploadPacing = true;
    public static int maxChunkUploadsPerFrame = 16;
    public static int maxChunkUploadKBPerFrame = 1536;

    // Particles
    public static boolean enableParticleThinning = true;
    public static double particleFullDistance = 20.0;
    public static double particleMaxDistance = 56.0;
    public static int particleMaxPerCell = 4;

    // Entity Pipeline
    public static boolean enableEntityLodCulling = true;
    public static boolean enableDenseEntityOptimization = true;
    public static int maxDropsPerCell = 3;
    public static int maxMobsPerCell = 10;
    public static double entityNearFullDistance = 20.0;
    public static double itemEntityMaxDistance = 28.0;
    public static double defaultEntityMaxDistance = 64.0;

    // 3D-Only FSR 1.0 Upscaler (default OFF; independent of presets)
    public static UpscaleMode upscaleMode = UpscaleMode.OFF;
    public static double upscaleSharpness = 0.50;

    public static void applyPreset(PresetMode mode) {
        applyPreset(mode, true);
    }

    public static void applyPreset(PresetMode mode, boolean saveToDisk) {
        activePreset = mode;
        switch (mode) {
            case OFF -> masterEnabled = false;
            case BALANCED -> {
                masterEnabled = true;
                enableBerLodCulling = true;
                nearFullDetailDistance = 24.0;
                pipeBerMaxDistance = 14.0;
                detailBerMaxDistance = 32.0;
                defaultBerMaxDistance = 48.0;
                globalBerMaxDistance = 96.0;
                minScreenSizePixels = 6.0;
                enableGlobalBerFrustumCulling = true;
                enableBerMeshCache = true;
                enableGpuInstancing = true;
                enableGpuHudCache = true;
                hudCacheRefreshHz = 30;
                enableGpuParticles = true;
                enableGpuHiZOcclusion = true;
                enableChunkHiZOcclusion = true;
                enableLightColorCache = true;
                enableShadowPassCulling = true;
                enableShadowBerMeshCache = true;
                enableChunkRebuildCoalescing = true;
                chunkCoalesceWindowMs = 80;
                enableChunkUploadPacing = true;
                maxChunkUploadsPerFrame = 16;
                maxChunkUploadKBPerFrame = 1536;
                enableParticleThinning = true;
                particleFullDistance = 20.0;
                particleMaxDistance = 56.0;
                particleMaxPerCell = 4;
                enableEntityLodCulling = true;
                enableDenseEntityOptimization = true;
                maxDropsPerCell = 3;
                maxMobsPerCell = 10;
                entityNearFullDistance = 20.0;
                itemEntityMaxDistance = 28.0;
                defaultEntityMaxDistance = 64.0;
            }
            case ULTRA -> {
                masterEnabled = true;
                enableBerLodCulling = true;
                nearFullDetailDistance = 16.0;
                pipeBerMaxDistance = 10.0;
                detailBerMaxDistance = 22.0;
                defaultBerMaxDistance = 34.0;
                globalBerMaxDistance = 72.0;
                minScreenSizePixels = 10.0;
                enableGlobalBerFrustumCulling = true;
                enableBerMeshCache = true;
                enableGpuInstancing = true;
                enableGpuHudCache = true;
                hudCacheRefreshHz = 20;
                enableGpuParticles = true;
                enableGpuHiZOcclusion = true;
                enableChunkHiZOcclusion = true;
                enableLightColorCache = true;
                enableShadowPassCulling = true;
                enableShadowBerMeshCache = true;
                enableChunkRebuildCoalescing = true;
                chunkCoalesceWindowMs = 140;
                enableChunkUploadPacing = true;
                maxChunkUploadsPerFrame = 12;
                maxChunkUploadKBPerFrame = 1024;
                enableParticleThinning = true;
                particleFullDistance = 14.0;
                particleMaxDistance = 40.0;
                particleMaxPerCell = 2;
                enableEntityLodCulling = true;
                enableDenseEntityOptimization = true;
                maxDropsPerCell = 2;
                maxMobsPerCell = 6;
                entityNearFullDistance = 14.0;
                itemEntityMaxDistance = 18.0;
                defaultEntityMaxDistance = 44.0;
            }
        }
        if (saveToDisk) {
            RenderPulsePlatform.saveConfig();
        }
    }
}
