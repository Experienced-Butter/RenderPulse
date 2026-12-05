package com.renderpulse.platform;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.function.Predicate;

/**
 * Lightweight loader-agnostic platform bridge shared across Forge, NeoForge, and Fabric targets.
 */
public final class RenderPulsePlatform {

    public static final String MOD_ID = "renderpulse";
    public static final String VERSION = "3.0.1";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static String loaderName = "unknown";
    private static String mcVersion = "unknown";
    private static Path gameDir = Path.of(".");
    private static Predicate<String> modLoadedCheck = id -> false;
    private static Runnable saveConfigHook = () -> {};
    private static volatile boolean externalHudCacheChecked = false;
    private static String externalHudCacheMod = null;

    private RenderPulsePlatform() {}

    public static void init(
            String loader,
            String mcVer,
            Path dir,
            Predicate<String> modCheck,
            Runnable saveHook
    ) {
        if (loader != null) loaderName = loader;
        if (mcVer != null) mcVersion = mcVer;
        if (dir != null) gameDir = dir;
        if (modCheck != null) modLoadedCheck = modCheck;
        if (saveHook != null) saveConfigHook = saveHook;
        externalHudCacheChecked = false;
        externalHudCacheMod = null;
    }

    public static String getLoaderName() {
        return loaderName;
    }

    public static String getMcVersion() {
        return mcVersion;
    }

    public static Path getGameDir() {
        return gameDir;
    }

    public static boolean isModLoaded(String modId) {
        try {
            return modLoadedCheck.test(modId);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Detects external multi-frame HUD FBO caching mods (e.g. Gnetum, Exordium) so RenderPulse
     * yields its own offscreen GPU HUD Cache automatically instead of fighting over Gui.render.
     */
    public static String getExternalHudCacheMod() {
        if (!externalHudCacheChecked) {
            if (isModLoaded("gnetum")) {
                externalHudCacheMod = "gnetum";
            } else if (isModLoaded("exordium")) {
                externalHudCacheMod = "exordium";
            } else {
                externalHudCacheMod = null;
            }
            externalHudCacheChecked = true;
        }
        return externalHudCacheMod;
    }

    public static void saveConfig() {
        try {
            saveConfigHook.run();
        } catch (Throwable t) {
            LOGGER.warn("Failed to persist RenderPulse config: {}", t.getMessage());
        }
    }
}
