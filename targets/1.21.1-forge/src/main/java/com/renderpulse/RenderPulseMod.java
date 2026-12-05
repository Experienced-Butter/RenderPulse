package com.renderpulse;

import com.renderpulse.client.BerCullingHelper;
import com.renderpulse.client.LightColorCache;
import com.renderpulse.client.RenderPulseBenchmark;
import com.renderpulse.client.RenderPulseCommands;
import com.renderpulse.client.RenderPulseHud;
import com.renderpulse.client.RenderPulseScreen;
import com.renderpulse.client.bercache.BerMeshCacheManager;
import com.renderpulse.client.hiz.HiZOcclusionCuller;
import com.renderpulse.client.hud.GpuHudCache;
import com.renderpulse.client.instancing.InstancedBerRenderer;
import com.renderpulse.client.particle.GpuParticleRenderer;
import com.renderpulse.client.upscale.WorldUpscaler;
import com.renderpulse.config.ForgeConfigBridge;
import com.renderpulse.platform.RenderPulsePlatform;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Thin Forge 1.21.1 entrypoint wiring RenderPulse v3.0 shared systems to Forge events.
 */
@Mod(RenderPulsePlatform.MOD_ID)
public class RenderPulseMod {

    public RenderPulseMod(FMLJavaModLoadingContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            RenderPulsePlatform.LOGGER.info("RenderPulse is client-only; skipping server initialization.");
            return;
        }

        RenderPulsePlatform.init(
                "Forge",
                "1.21.1",
                FMLPaths.GAMEDIR.get(),
                id -> ModList.get().isLoaded(id),
                ForgeConfigBridge::saveToSpec
        );

        context.registerConfig(ModConfig.Type.CLIENT, ForgeConfigBridge.CLIENT_SPEC);
        context.registerExtensionPoint(
                ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new RenderPulseScreen(parent))
        );

        IEventBus modBus = context.getModEventBus();
        modBus.addListener((ModConfigEvent.Loading e) -> {
            if (e.getConfig().getSpec() == ForgeConfigBridge.CLIENT_SPEC) {
                ForgeConfigBridge.syncFromSpec();
            }
        });
        modBus.addListener((ModConfigEvent.Reloading e) -> {
            if (e.getConfig().getSpec() == ForgeConfigBridge.CLIENT_SPEC) {
                ForgeConfigBridge.syncFromSpec();
                BerCullingHelper.invalidateCache();
                GpuHudCache.invalidate();
            }
        });
        modBus.addListener((RegisterKeyMappingsEvent e) -> {
            e.register(RenderPulseHud.TOGGLE_HUD_KEY);
            e.register(RenderPulseHud.OPEN_GUI_KEY);
        });
        modBus.addListener((RegisterClientReloadListenersEvent e) -> {
            e.registerReloadListener((ResourceManagerReloadListener) rm -> BerMeshCacheManager.onResourceReload());
            e.registerReloadListener((ResourceManagerReloadListener) rm -> InstancedBerRenderer.onResourceReload());
        });

        IEventBus bus = MinecraftForge.EVENT_BUS;
        bus.addListener((TickEvent.ClientTickEvent e) -> {
            if (e.phase == TickEvent.Phase.START) {
                RenderPulseHud.onClientTickStart();
            } else if (e.phase == TickEvent.Phase.END) {
                RenderPulseHud.onClientTickEnd();
            }
        });
        bus.addListener((RegisterClientCommandsEvent e) -> RenderPulseCommands.register(e.getDispatcher()));

        bus.addListener(EventPriority.HIGH, (RenderLevelStageEvent e) -> {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
                BerMeshCacheManager.onRenderLevelStageOpaque(e.getCamera(), e.getPoseStack(), e.getProjectionMatrix());
            }
        });
        bus.addListener(EventPriority.NORMAL, (RenderLevelStageEvent e) -> {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
                InstancedBerRenderer.onRenderLevelStage(e.getPoseStack(), e.getProjectionMatrix());
            }
        });
        bus.addListener(EventPriority.LOW, (RenderLevelStageEvent e) -> {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
                HiZOcclusionCuller.onAfterBlockEntitiesStage();
            }
        });
        bus.addListener((RenderLevelStageEvent e) -> {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
                BerMeshCacheManager.onRenderLevelStageTranslucent(e.getCamera(), e.getPoseStack(), e.getProjectionMatrix());
            }
        });
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
            RenderPulseBenchmark.onLoggingOut();
            BerMeshCacheManager.onLoggingOut();
            InstancedBerRenderer.onLoggingOut();
            HiZOcclusionCuller.onLoggingOut();
            GpuHudCache.onLoggingOut();
            GpuParticleRenderer.onLoggingOut();
            LightColorCache.clear();
            WorldUpscaler.onLoggingOut();
        });

        RenderPulsePlatform.LOGGER.info("RenderPulse v{} (Forge 1.21.1) initialized.", RenderPulsePlatform.VERSION);
    }
}
