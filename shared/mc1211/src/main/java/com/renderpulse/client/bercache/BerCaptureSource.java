package com.renderpulse.client.bercache;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * MC 1.21.1 MultiBufferSource capturer backed by ByteBufferBuilder + MeshData
 * so Oculus/Iris extended vertex formats work natively across all mods.
 */
public final class BerCaptureSource implements MultiBufferSource {

    public record CapturedSlice(RenderType renderType, VertexFormat format, byte[] vertexBytes, int vertexSize, int vertexCount) {}

    public record CaptureResult(List<CapturedSlice> slices, long contentHash, boolean unsupported, String rejectReason) {}

    private static final int INITIAL_BUILDER_BYTES = 4096;
    private static final int MAX_RENDER_TYPES_PER_BER = 12;

    private static final class NoopVertexConsumer implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x, float y, float z) { return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }

    private static final class PooledBuilder {
        final ByteBufferBuilder byteBuf = new ByteBufferBuilder(INITIAL_BUILDER_BYTES);
        BufferBuilder builder = null;
    }

    private final Map<RenderType, PooledBuilder> builderPool = new HashMap<>(16);
    private final List<RenderType> usedTypes = new ArrayList<>(4);
    private boolean unsupported = false;
    private String rejectReason = null;

    public static boolean isTransparentRenderType(RenderType rt) {
        if (rt == null) return false;
        String s = rt.toString();
        return s.contains("translucent_transparency") || s.contains("additive_transparency");
    }

    public void beginCapture() {
        discardActiveBuilders();
        usedTypes.clear();
        unsupported = false;
        rejectReason = null;
    }

    @Override
    public VertexConsumer getBuffer(RenderType rt) {
        if (unsupported || rt == null) {
            return new NoopVertexConsumer();
        }
        VertexFormat.Mode mode = rt.mode();
        if (mode != VertexFormat.Mode.QUADS && mode != VertexFormat.Mode.TRIANGLES) {
            unsupported = true;
            rejectReason = "mode:" + mode.name();
            return new NoopVertexConsumer();
        }
        String reason = detectUnsupportedReason(rt);
        if (reason != null) {
            unsupported = true;
            rejectReason = reason;
            return new NoopVertexConsumer();
        }

        PooledBuilder pb = builderPool.get(rt);
        if (pb == null) {
            if (usedTypes.size() >= MAX_RENDER_TYPES_PER_BER) {
                unsupported = true;
                rejectReason = "too_many_rt";
                return new NoopVertexConsumer();
            }
            pb = new PooledBuilder();
            builderPool.put(rt, pb);
        } else if (pb.builder == null && usedTypes.size() >= MAX_RENDER_TYPES_PER_BER) {
            unsupported = true;
            rejectReason = "too_many_rt";
            return new NoopVertexConsumer();
        }

        if (pb.builder == null) {
            pb.byteBuf.clear();
            pb.builder = new BufferBuilder(pb.byteBuf, mode, rt.format());
            usedTypes.add(rt);
        }
        return pb.builder;
    }

    public CaptureResult endCapture() {
        List<CapturedSlice> slices = unsupported ? null : new ArrayList<>(usedTypes.size());
        long hash = 0xCBF29CE484222325L;

        try {
            for (int i = 0; i < usedTypes.size(); i++) {
                RenderType rt = usedTypes.get(i);
                PooledBuilder pb = builderPool.get(rt);
                if (pb == null || pb.builder == null) {
                    continue;
                }
                MeshData mesh = null;
                try {
                    mesh = pb.builder.build();
                    pb.builder = null;
                    if (mesh != null && !unsupported) {
                        ByteBuffer vb = mesh.vertexBuffer();
                        int len = vb.remaining();
                        MeshData.DrawState ds = mesh.drawState();
                        VertexFormat actualFmt = ds != null && ds.format() != null ? ds.format() : rt.format();
                        int vertexSize = actualFmt.getVertexSize();
                        int vertexCount = ds != null ? ds.vertexCount() : (vertexSize > 0 ? len / vertexSize : 0);
                        if (len > 0 && vertexSize > 0 && vertexCount > 0 && len == vertexCount * vertexSize) {
                            byte[] raw = new byte[len];
                            vb.get(raw);
                            slices.add(new CapturedSlice(rt, actualFmt, raw, vertexSize, vertexCount));
                            hash = mixHash(hash, rt.hashCode(), raw);
                        } else if (len > 0) {
                            unsupported = true;
                            rejectReason = "stride_mismatch";
                        }
                    }
                } finally {
                    pb.builder = null;
                    if (mesh != null) {
                        mesh.close();
                    }
                    pb.byteBuf.clear();
                }
            }
        } finally {
            discardActiveBuilders();
            usedTypes.clear();
        }

        if (unsupported || slices == null || slices.isEmpty()) {
            return new CaptureResult(List.of(), 0L, unsupported, rejectReason);
        }
        return new CaptureResult(slices, hash, false, null);
    }

    public void destroyAll() {
        discardActiveBuilders();
        usedTypes.clear();
        for (PooledBuilder pb : builderPool.values()) {
            pb.byteBuf.close();
        }
        builderPool.clear();
        unsupported = false;
        rejectReason = null;
    }

    private void discardActiveBuilders() {
        for (int i = 0; i < usedTypes.size(); i++) {
            PooledBuilder pb = builderPool.get(usedTypes.get(i));
            if (pb != null) {
                if (pb.builder != null) {
                    try {
                        pb.byteBuf.discard();
                    } catch (Throwable ignored) {}
                    pb.builder = null;
                }
                pb.byteBuf.clear();
            }
        }
    }

    private static String detectUnsupportedReason(RenderType rt) {
        String s = rt.toString();
        if (s.contains("glint") || s.contains("entity_glint") || s.contains("armor_glint")) return "glint";
        if (s.contains("crumbling")) return "crumbling";
        if (s.contains("lines") || s.contains("line_strip")) return "lines";
        if (s.contains("beacon_beam")) return "beacon_beam";
        if (s.contains("end_portal") || s.contains("end_gateway")) return "end_portal";
        if (s.contains("lightning") || s.contains("energy_swirl")) return "fx_shader";
        if (rt.format().getVertexSize() <= 0) return "empty_fmt";
        return null;
    }

    private static long mixHash(long h, int rtHash, byte[] data) {
        h ^= rtHash;
        h *= 0x100000001B3L;
        h ^= data.length;
        h *= 0x100000001B3L;
        int step = Math.max(1, data.length / 64);
        for (int i = 0; i < data.length; i += step) {
            h ^= (data[i] & 0xFFL);
            h *= 0x100000001B3L;
        }
        return h;
    }
}
