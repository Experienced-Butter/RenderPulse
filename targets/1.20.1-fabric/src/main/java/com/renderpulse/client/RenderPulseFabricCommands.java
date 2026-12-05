package com.renderpulse.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.renderpulse.client.bercache.BerMeshCacheManager;
import com.renderpulse.client.hiz.HiZOcclusionCuller;
import com.renderpulse.client.hud.GpuHudCache;
import com.renderpulse.config.RenderPulseConfigData;
import com.renderpulse.config.RenderPulseConfigData.PresetMode;
import com.renderpulse.config.RenderPulseConfigData.UpscaleMode;
import com.renderpulse.platform.RenderPulsePlatform;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Client-side /renderpulse commands for Fabric 1.20.1.
 */
public final class RenderPulseFabricCommands {

    private RenderPulseFabricCommands() {}

    public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(ClientCommandManager.literal("renderpulse")
                .executes(ctx -> {
                    Minecraft.getInstance().tell(() -> Minecraft.getInstance().setScreen(new RenderPulseScreen(null)));
                    return 1;
                })
                .then(ClientCommandManager.literal("gui")
                        .executes(ctx -> {
                            Minecraft.getInstance().tell(() -> Minecraft.getInstance().setScreen(new RenderPulseScreen(null)));
                            return 1;
                        }))
                .then(ClientCommandManager.literal("hud")
                        .executes(ctx -> {
                            boolean next = !RenderPulseConfigData.showProfilerHud;
                            RenderPulseConfigData.showProfilerHud = next;
                            GpuHudCache.invalidate();
                            RenderPulsePlatform.saveConfig();
                            ctx.getSource().sendFeedback(Component.literal(
                                    "§b[RenderPulse] §fProfiler HUD is now " + (next ? "§aON" : "§cOFF")));
                            return 1;
                        }))
                .then(ClientCommandManager.literal("preset")
                        .then(ClientCommandManager.literal("balanced")
                                .executes(ctx -> applyPreset(ctx.getSource(), PresetMode.BALANCED,
                                        "§aBALANCED (Visual-Lossless near player)")))
                        .then(ClientCommandManager.literal("ultra")
                                .executes(ctx -> applyPreset(ctx.getSource(), PresetMode.ULTRA,
                                        "§eULTRA (Aggressive FPS boost)")))
                        .then(ClientCommandManager.literal("off")
                                .executes(ctx -> applyPreset(ctx.getSource(), PresetMode.OFF,
                                        "§cOFF (Vanilla baseline for A/B comparison)"))))
                .then(ClientCommandManager.literal("upscale")
                        .then(ClientCommandManager.literal("off")
                                .executes(ctx -> applyUpscale(ctx.getSource(), UpscaleMode.OFF)))
                        .then(ClientCommandManager.literal("85")
                                .executes(ctx -> applyUpscale(ctx.getSource(), UpscaleMode.QUALITY_85)))
                        .then(ClientCommandManager.literal("75")
                                .executes(ctx -> applyUpscale(ctx.getSource(), UpscaleMode.BALANCED_75)))
                        .then(ClientCommandManager.literal("67")
                                .executes(ctx -> applyUpscale(ctx.getSource(), UpscaleMode.PERFORMANCE_67))))
                .then(ClientCommandManager.literal("bench")
                        .executes(ctx -> {
                            RenderPulseBenchmark.start(6);
                            return 1;
                        })
                        .then(ClientCommandManager.argument("seconds", IntegerArgumentType.integer(3, 30))
                                .executes(ctx -> {
                                    RenderPulseBenchmark.start(IntegerArgumentType.getInteger(ctx, "seconds"));
                                    return 1;
                                })))
                .then(ClientCommandManager.literal("diag")
                        .executes(ctx -> {
                            RenderPulseDiagnostics.runAndReport(ctx.getSource()::sendFeedback);
                            return 1;
                        }))
                .then(ClientCommandManager.literal("cache")
                        .then(ClientCommandManager.literal("clear")
                                .executes(ctx -> {
                                    BerMeshCacheManager.invalidateAll();
                                    ctx.getSource().sendFeedback(Component.literal(
                                            "§b[RenderPulse] §a已清空全部 BER GPU VBO 缓存，将在接下来几帧内自动重建。"));
                                    return 1;
                                })))
                .then(ClientCommandManager.literal("status")
                        .executes(ctx -> {
                            boolean active = RenderPulseConfigData.masterEnabled;
                            ctx.getSource().sendFeedback(Component.literal(String.format(Locale.ROOT,
                                    "§b[RenderPulse] §fState: %s §7| VBO: §b%d hit/%d draws §7| Hi-Z: §a%d/%d §7| Java BER: §f%d §7(§e%.2f ms/f§7)",
                                    active ? "§aACTIVE" : "§cOFF",
                                    BerMeshCacheManager.getLastCachedHits(),
                                    BerMeshCacheManager.getLastDrawCalls(),
                                    HiZOcclusionCuller.getLastCulledCount(),
                                    HiZOcclusionCuller.getLastTestedCount(),
                                    RenderPulseProfiler.getBerRenderedPerFrame(),
                                    RenderPulseProfiler.getBerTotalMsPerFrame())));
                            return 1;
                        }))
        );
    }

    private static int applyPreset(FabricClientCommandSource source, PresetMode mode, String label) {
        RenderPulseConfigData.applyPreset(mode);
        BerCullingHelper.invalidateCache();
        GpuHudCache.invalidate();
        HiZOcclusionCuller.invalidateDepthCache();
        if (mode == PresetMode.OFF) {
            BerMeshCacheManager.invalidateAll();
        }
        source.sendFeedback(Component.literal("§b[RenderPulse] §fPreset switched to " + label));
        return 1;
    }

    private static int applyUpscale(FabricClientCommandSource source, UpscaleMode mode) {
        RenderPulseConfigData.upscaleMode = mode;
        HiZOcclusionCuller.invalidateDepthCache();
        RenderPulsePlatform.saveConfig();
        source.sendFeedback(Component.literal("§b[RenderPulse] §fFSR 1.0 Upscaler: §d" + mode.name()));
        return 1;
    }
}
