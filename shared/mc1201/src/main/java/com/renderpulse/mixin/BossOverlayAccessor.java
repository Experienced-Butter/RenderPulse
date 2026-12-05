package com.renderpulse.mixin;

import net.minecraft.client.gui.components.BossHealthOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(BossHealthOverlay.class)
public interface BossOverlayAccessor {

    @Accessor("events")
    Map<?, ?> renderpulse$getEvents();
}
