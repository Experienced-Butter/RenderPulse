package com.renderpulse.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes Minecraft#fps on MC 1.19.2 where Minecraft#getFps() does not exist yet.
 */
@Mixin(Minecraft.class)
public interface MinecraftFpsAccessor {

    @Accessor("fps")
    static int renderpulse$getFps() {
        throw new AssertionError();
    }
}
