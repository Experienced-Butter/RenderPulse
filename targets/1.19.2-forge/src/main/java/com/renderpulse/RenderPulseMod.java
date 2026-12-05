package com.renderpulse;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Matrix4f;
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
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.GuiOverlayManager;
import net.minecraftforge.client.gui.overlay.NamedGuiOverlay;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.IExtensionPoint;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.network.NetworkConstants;
import org.lwjgl.opengl.GL11;

/**
 * Thin Forge 1.19.2 entrypoint wiring RenderPulse v3.0 shared systems to Forge events.
 */
@Mod(RenderPulsePlatform.MOD_ID)
public class RenderPulseMod {

    private static final ResourceLocation YSM_EXTRA_PLAYER_ID =
            new ResourceLocation("yes_steve_model", "ysm_extra_player");
    private static NamedGuiOverlay ysmExtraPlayerOverlay = null;
    private static boolean ysmFallbackLookedUp = false;

    public RenderPulseMod() {
        ModLoadingContext.get().registerExtensionPoint(
                IExtensionPoint.DisplayTest.class,
                () -> new IExtensionPoint.DisplayTest(() -> NetworkConstants.IGNORESERVERONLY, (a, b) -> true)
        );

        if (FMLEnvironment.dist != Dist.CLIENT) {
            RenderPulsePlatform.LOGGER.info("RenderPulse is client-only; skipping server initialization.");
            return;
        }

        RenderPulsePlatform.init(
                "Forge",
                "1.19.2",
                FMLPaths.GAMEDIR.get(),
                id -> ModList.get().isLoaded(id),
                ForgeConfigBridge::saveToSpec
        );

        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, ForgeConfigBridge.CLIENT_SPEC);
        ModLoadingContext.get().registerExtensionPoint(
                ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new RenderPulseScreen(parent))
        );

        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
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

        GpuHudCache.setYsmLiveHook((mc, poseStack, partialTick) -> {
            NamedGuiOverlay overlay = ysmExtraPlayerOverlay;
            if (overlay == null && !ysmFallbackLookedUp) {
                ysmFallbackLookedUp = true;
                overlay = GuiOverlayManager.findOverlay(YSM_EXTRA_PLAYER_ID);
                if (overlay != null) {
                    ysmExtraPlayerOverlay = overlay;
                }
            }
            if (overlay == null || !(mc.gui instanceof ForgeGui forgeGui)) {
                return;
            }
            mc.getMainRenderTarget().bindWrite(true);
            ShaderInstance activeShader = RenderSystem.getShader();
            if (activeShader != null) {
                activeShader.clear();
            }
            RenderSystem.disableScissor();
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.clearDepth(1.0);
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, net.minecraft.client.Minecraft.ON_OSX);
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);

            Matrix4f prevProj = RenderSystem.getProjectionMatrix();
            Window win = mc.getWindow();
            Matrix4f ortho = Matrix4f.orthographic(
                    0.0F,
                    (float) ((double) win.getWidth() / win.getGuiScale()),
                    0.0F,
                    (float) ((double) win.getHeight() / win.getGuiScale()),
                    1000.0F,
                    3000.0F
            );
            RenderSystem.setProjectionMatrix(ortho);
            PoseStack mv = RenderSystem.getModelViewStack();
            mv.pushPose();
            mv.setIdentity();
            mv.translate(0.0, 0.0, -2000.0);
            RenderSystem.applyModelViewMatrix();
            try {
                forgeGui.setupOverlayRenderState(true, false);
                overlay.overlay().render(forgeGui, poseStack, partialTick, win.getGuiScaledWidth(), win.getGuiScaledHeight());
                mc.renderBuffers().bufferSource().endBatch();
            } finally {
                mv.popPose();
                RenderSystem.applyModelViewMatrix();
                RenderSystem.setProjectionMatrix(prevProj);
                RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            }
        });

        IEventBus bus = MinecraftForge.EVENT_BUS;
        bus.addListener((TickEvent.ClientTickEvent e) -> {
            if (e.phase == TickEvent.Phase.START) {
                RenderPulseHud.onClientTickStart();
            } else if (e.phase == TickEvent.Phase.END) {
                RenderPulseHud.onClientTickEnd();
            }
        });
        bus.addListener(EventPriority.HIGHEST, (RenderGuiOverlayEvent.Pre e) -> {
            if (!GpuHudCache.isCapturing()) return;
            if (e.getOverlay() == VanillaGuiOverlay.VIGNETTE.type()) {
                e.setCanceled(true);
            } else if (YSM_EXTRA_PLAYER_ID.equals(e.getOverlay().id())) {
                if (GpuHudCache.hasYsmLiveHook()) {
                    ysmExtraPlayerOverlay = e.getOverlay();
                    e.setCanceled(true);
                }
            }
        });
        bus.addListener((RenderGuiOverlayEvent.Post e) -> {
            if (e.getOverlay() == VanillaGuiOverlay.DEBUG_TEXT.type()) {
                RenderPulseHud.renderProfilerOverlay(e.getPoseStack());
            }
        });
        bus.addListener((RenderLevelStageEvent e) -> {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
                BerMeshCacheManager.onRenderLevelStageTranslucent(e.getCamera(), e.getPoseStack(), e.getProjectionMatrix());
            }
        });
        bus.addListener((RegisterClientCommandsEvent e) -> RenderPulseCommands.register(e.getDispatcher()));
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
            ysmExtraPlayerOverlay = null;
            ysmFallbackLookedUp = false;
            RenderPulseBenchmark.onLoggingOut();
            BerMeshCacheManager.onLoggingOut();
            InstancedBerRenderer.onLoggingOut();
            HiZOcclusionCuller.onLoggingOut();
            GpuHudCache.onLoggingOut();
            GpuParticleRenderer.onLoggingOut();
            LightColorCache.clear();
            WorldUpscaler.onLoggingOut();
        });

        RenderPulsePlatform.LOGGER.info("RenderPulse v{} (Forge 1.19.2) initialized.", RenderPulsePlatform.VERSION);
    }
}
