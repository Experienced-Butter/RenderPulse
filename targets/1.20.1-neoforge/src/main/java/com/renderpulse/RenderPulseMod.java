package com.renderpulse;

import com.renderpulse.platform.RenderPulsePlatform;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.IExtensionPoint;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkConstants;

/**
 * Dedicated-server-safe NeoForge 1.20.1 entrypoint.
 * Keeps zero references to client-only classes so dropping the JAR onto a server never crashes.
 */
@Mod(RenderPulsePlatform.MOD_ID)
public class RenderPulseMod {

    public RenderPulseMod() {
        ModLoadingContext.get().registerExtensionPoint(
                IExtensionPoint.DisplayTest.class,
                () -> new IExtensionPoint.DisplayTest(() -> NetworkConstants.IGNORESERVERONLY, (a, b) -> true)
        );

        if (FMLEnvironment.dist != Dist.CLIENT) {
            RenderPulsePlatform.LOGGER.info("RenderPulse is client-only; skipping server initialization.");
            return;
        }

        com.renderpulse.client.RenderPulseClientInit.init();
    }
}
