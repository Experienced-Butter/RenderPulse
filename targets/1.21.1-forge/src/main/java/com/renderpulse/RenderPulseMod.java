package com.renderpulse;

import com.renderpulse.platform.RenderPulsePlatform;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Dedicated-server-safe Forge 1.21.1 entrypoint.
 * Keeps zero references to client-only classes so dropping the JAR onto a server never crashes.
 */
@Mod(RenderPulsePlatform.MOD_ID)
public class RenderPulseMod {

    public RenderPulseMod(FMLJavaModLoadingContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            RenderPulsePlatform.LOGGER.info("RenderPulse is client-only; skipping server initialization.");
            return;
        }

        com.renderpulse.client.RenderPulseClientInit.init(context);
    }
}
