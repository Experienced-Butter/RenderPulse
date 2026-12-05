package com.renderpulse.mixin;

import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Gui.class)
public interface GuiHudAccessor {

    @Accessor("overlayMessageTime")
    int renderpulse$getOverlayMessageTime();

    @Accessor("titleTime")
    int renderpulse$getTitleTime();

    @Accessor("toolHighlightTimer")
    int renderpulse$getToolHighlightTimer();
}
