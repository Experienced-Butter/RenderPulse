package com.renderpulse.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.renderpulse.client.bercache.BerMeshCacheManager;
import com.renderpulse.client.hiz.HiZOcclusionCuller;
import com.renderpulse.client.hud.GpuHudCache;
import com.renderpulse.config.RenderPulseConfigData;
import com.renderpulse.platform.RenderPulsePlatform;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Client-side /renderpulse commands for Forge.
 */
public final class RenderPulseCommands {

    private RenderPulseCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("renderpulse")
                .executes(ctx -> {
                    net.minecraft.client.Minecraft.getInstance().tell(() ->
                            net.minecraft.client.Minecraft.getInstance().setScreen(new RenderPulseScreen(null)));
                    return 1;
                })
                .then(Commands.literal("gui")
                        .executes(ctx -> {
                            net.minecraft.client.Minecraft.getInstance().tell(() ->
                                    net.minecraft.client.Minecraft.getInstance().setScreen(new RenderPulseScreen(null)));
                            return 1;
                        }))
                .then(Commands.literal("hud")
                        .executes(ctx -> {
                            boolean next = !RenderPulseConfigData.showProfilerHud;
                            RenderPulseConfigData.showProfilerHud = next;
                            GpuHudCache.invalidate();
                            RenderPulsePlatform.saveConfig();
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "§b[RenderPulse] §fProfiler HUD is now " + (next ? "§aON" : "§cOFF")), false);
                            return 1;
                        }))
                .then(Commands.literal("preset")
                        .then(Commands.literal("balanced")
                                .executes(ctx -> applyPreset(ctx.getSource(), RenderPulseConfigData.PresetMode.BALANCED,
                                        "§aBALANCED (Visual-Lossless near player)")))
                        .then(Commands.literal("ultra")
                                .executes(ctx -> applyPreset(ctx.getSource(), RenderPulseConfigData.PresetMode.ULTRA,
                                        "§eULTRA (Aggressive FPS boost)")))
                        .then(Commands.literal("off")
                                .executes(ctx -> applyPreset(ctx.getSource(), RenderPulseConfigData.PresetMode.OFF,
                                        "§cOFF (Vanilla baseline for A/B comparison)"))))
                .then(Commands.literal("upscale")
                        .then(Commands.literal("off")
                                .executes(ctx -> applyUpscale(ctx.getSource(), RenderPulseConfigData.UpscaleMode.OFF)))
                        .then(Commands.literal("85")
                                .executes(ctx -> applyUpscale(ctx.getSource(), RenderPulseConfigData.UpscaleMode.QUALITY_85)))
                        .then(Commands.literal("75")
                                .executes(ctx -> applyUpscale(ctx.getSource(), RenderPulseConfigData.UpscaleMode.BALANCED_75)))
                        .then(Commands.literal("67")
                                .executes(ctx -> applyUpscale(ctx.getSource(), RenderPulseConfigData.UpscaleMode.PERFORMANCE_67))))
                .then(Commands.literal("bench")
                        .executes(ctx -> {
                            RenderPulseBenchmark.start(6);
                            return 1;
                        })
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(3, 30))
                                .executes(ctx -> {
                                    RenderPulseBenchmark.start(IntegerArgumentType.getInteger(ctx, "seconds"));
                                    return 1;
                                })))
                .then(Commands.literal("diag")
                        .executes(ctx -> {
                            RenderPulseDiagnostics.runAndReport(ctx.getSource());
                            return 1;
                        }))
                .then(Commands.literal("cache")
                        .then(Commands.literal("clear")
                                .executes(ctx -> {
                                    BerMeshCacheManager.invalidateAll();
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§b[RenderPulse] §a已清空全部 BER GPU VBO 缓存，将在接下来几帧内自动重建。"), false);
                                    return 1;
                                })))
                .then(Commands.literal("status")
                        .executes(ctx -> {
                            boolean active = RenderPulseConfigData.masterEnabled;
                            ctx.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                                    "§b[RenderPulse] §fState: %s §7| VBO: §b%d hit/%d draws §7| Hi-Z: §a%d/%d §7| Java BER: §f%d §7(§e%.2f ms/f§7)",
                                    active ? "§aACTIVE" : "§cOFF",
                                    BerMeshCacheManager.getLastCachedHits(),
                                    BerMeshCacheManager.getLastDrawCalls(),
                                    HiZOcclusionCuller.getLastCulledCount(),
                                    HiZOcclusionCuller.getLastTestedCount(),
                                    RenderPulseProfiler.getBerRenderedPerFrame(),
                                    RenderPulseProfiler.getBerTotalMsPerFrame())), false);
                            return 1;
                        }))
        );
    }

    private static int applyPreset(CommandSourceStack source, RenderPulseConfigData.PresetMode mode, String label) {
        RenderPulseConfigData.applyPreset(mode);
        BerCullingHelper.invalidateCache();
        GpuHudCache.invalidate();
        HiZOcclusionCuller.invalidateDepthCache();
        if (mode == RenderPulseConfigData.PresetMode.OFF) {
            BerMeshCacheManager.invalidateAll();
        }
        source.sendSuccess(() -> Component.literal("§b[RenderPulse] §fPreset switched to " + label), false);
        return 1;
    }

    private static int applyUpscale(CommandSourceStack source, RenderPulseConfigData.UpscaleMode mode) {
        RenderPulseConfigData.upscaleMode = mode;
        HiZOcclusionCuller.invalidateDepthCache();
        RenderPulsePlatform.saveConfig();
        source.sendSuccess(() -> Component.literal("§b[RenderPulse] §fFSR 1.0 Upscaler: §d" + mode.name()), false);
        return 1;
    }
}
