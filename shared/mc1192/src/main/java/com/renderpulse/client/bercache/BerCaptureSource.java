package com.renderpulse.client.bercache;

import com.mojang.blaze3d.vertex.BufferBuilder;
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
 * Captures vanilla and modded MultiBufferSource submissions for a single BlockEntity
 * into reusable BufferBuilders so Oculus/Iris extended vertex formats work natively.
 */
public final class BerCaptureSource implements MultiBufferSource {

    public record CapturedSlice(RenderType renderType, VertexFormat format, byte[] vertexBytes, int vertexSize, int vertexCount) {}

    public record CaptureResult(List<CapturedSlice> slices, long contentHash, boolean unsupported, String rejectReason) {}

    private static final int INITIAL_BUILDER_BYTES = 4096;
    private static final int MAX_RENDER_TYPES_PER_BER = 12;

    private static final class NoopVertexConsumer implements VertexConsumer {
        @Override public VertexConsumer vertex(double x, double y, double z) { return this; }
        @Override public VertexConsumer color(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer uv(float u, float v) { return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
        @Override public VertexConsumer uv2(int u, int v) { return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { return this; }
        @Override public void endVertex() {}
        @Override public void defaultColor(int r, int g, int b, int a) {}
        @Override public void unsetDefaultColor() {}
    }

    private final Map<RenderType, BufferBuilder> builderPool = new HashMap<>(16);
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

        BufferBuilder bb = builderPool.get(rt);
        if (bb == null) {
            if (usedTypes.size() >= MAX_RENDER_TYPES_PER_BER) {
                unsupported = true;
                rejectReason = "too_many_rt";
                return new NoopVertexConsumer();
            }
            bb = new BufferBuilder(INITIAL_BUILDER_BYTES);
            builderPool.put(rt, bb);
        } else if (!bb.building() && usedTypes.size() >= MAX_RENDER_TYPES_PER_BER) {
            unsupported = true;
            rejectReason = "too_many_rt";
            return new NoopVertexConsumer();
        }

        if (!bb.building()) {
            bb.begin(mode, rt.format());
            usedTypes.add(rt);
        }
        return bb;
    }

    public CaptureResult endCapture() {
        List<CapturedSlice> slices = unsupported ? null : new ArrayList<>(usedTypes.size());
        long hash = 0xCBF29CE484222325L;

        try {
            for (int i = 0; i < usedTypes.size(); i++) {
                RenderType rt = usedTypes.get(i);
                BufferBuilder bb = builderPool.get(rt);
                if (bb == null || !bb.building()) {
                    continue;
                }
                BufferBuilder.RenderedBuffer rb = null;
                try {
                    rb = bb.endOrDiscardIfEmpty();
                    if (rb != null && !unsupported) {
                        ByteBuffer vb = rb.vertexBuffer();
                        int len = vb.remaining();
                        BufferBuilder.DrawState ds = rb.drawState();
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
                    if (rb != null) {
                        rb.release();
                    }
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
        builderPool.clear();
        unsupported = false;
        rejectReason = null;
    }

    private void discardActiveBuilders() {
        for (int i = 0; i < usedTypes.size(); i++) {
            BufferBuilder bb = builderPool.get(usedTypes.get(i));
            if (bb != null && bb.building()) {
                try {
                    bb.discard();
                } catch (Throwable ignored) {}
            }
        }
    }

    private static String detectUnsupportedReason(RenderType rt) {
        if (rt.isOutline()) return "isOutline";
        String s = rt.toString();
        if (s.contains("glint")) return "glint";
        if (s.contains("end_portal") || s.contains("end_gateway")) return "portal";
        if (s.contains("lightning")) return "lightning";
        if (s.contains("crumbling")) return "crumbling";
        if (s.contains("water_mask")) return "water_mask";
        return null;
    }

    private static long mixHash(long h, int rtHash, byte[] raw) {
        h ^= rtHash;
        h *= 0x100000001B3L;
        h ^= raw.length;
        h *= 0x100000001B3L;
        int step = raw.length <= 2048 ? 1 : 4;
        for (int i = 0; i < raw.length; i += step) {
            h ^= (raw[i] & 0xFFL);
            h *= 0x100000001B3L;
        }
        return h;
    }
}
