package com.renderpulse.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.nio.ByteBuffer;

/**
 * Exposes BufferBuilder backing storage and cursor fields so CachedBerSection can merge
 * raw captured vertex slices cleanly across both Forge and Fabric 1.20.1.
 */
@Mixin(BufferBuilder.class)
public interface BufferBuilderAccessor {

    @Accessor("format")
    VertexFormat renderpulse$getFormat();

    @Accessor("buffer")
    ByteBuffer renderpulse$getBuffer();

    @Accessor("nextElementByte")
    int renderpulse$getNextElementByte();

    @Accessor("nextElementByte")
    void renderpulse$setNextElementByte(int value);

    @Accessor("vertices")
    int renderpulse$getVertices();

    @Accessor("vertices")
    void renderpulse$setVertices(int value);

    @Invoker("ensureCapacity")
    void renderpulse$invokeEnsureCapacity(int size);
}
