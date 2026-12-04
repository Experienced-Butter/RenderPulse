package com.renderpulse.client.instancing;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MC 1.21.1 MultiBufferSource vertex capturer for static BlockEntity geometry.
 * Automatically flushes the previous pending vertex on each addVertex(...) call and on buildMesh().
 */
public final class CaptureBufferSource implements MultiBufferSource {

    private final Map<ResourceLocation, VertexCollector> collectors = new LinkedHashMap<>();
    private boolean unsupported = false;

    private static final VertexConsumer NOOP_CONSUMER = new VertexConsumer() {
        @Override public VertexConsumer addVertex(float x, float y, float z) { return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    };

    @Override
    public VertexConsumer getBuffer(RenderType renderType) {
        if (unsupported) {
            return NOOP_CONSUMER;
        }
        VertexFormat.Mode mode = renderType.mode();
        if (mode != VertexFormat.Mode.QUADS && mode != VertexFormat.Mode.TRIANGLES) {
            unsupported = true;
            return NOOP_CONSUMER;
        }
        String rtStr = renderType.toString();
        if (rtStr.contains("translucent_transparency")
                || rtStr.contains("additive_transparency")
                || rtStr.contains("glint")
                || rtStr.contains("no_texture")) {
            unsupported = true;
            return NOOP_CONSUMER;
        }
        ResourceLocation tex = extractTexture(rtStr);
        if (tex == null) {
            unsupported = true;
            return NOOP_CONSUMER;
        }
        VertexCollector existing = collectors.get(tex);
        if (existing != null) {
            if (existing.mode != mode) {
                unsupported = true;
                return NOOP_CONSUMER;
            }
            return existing;
        }
        VertexCollector created = new VertexCollector(mode);
        collectors.put(tex, created);
        return created;
    }

    public CapturedMesh buildMesh() {
        if (unsupported) {
            return null;
        }
        List<CapturedMesh.SubMesh> meshes = new ArrayList<>();
        for (Map.Entry<ResourceLocation, VertexCollector> e : collectors.entrySet()) {
            VertexCollector vc = e.getValue();
            vc.flushPending();
            float[] tris = vc.toTriangleArray();
            int triVertCount = tris.length / CapturedMesh.FLOATS_PER_VERTEX;
            if (triVertCount > 0) {
                meshes.add(new CapturedMesh.SubMesh(e.getKey(), tris, triVertCount));
            }
        }
        if (meshes.isEmpty() || meshes.size() > 8) {
            for (CapturedMesh.SubMesh sm : meshes) sm.destroy();
            return null;
        }
        return new CapturedMesh(meshes);
    }

    private static ResourceLocation extractTexture(String rtStr) {
        int optIdx = rtStr.indexOf("texture[Optional[");
        if (optIdx >= 0) {
            int start = optIdx + "texture[Optional[".length();
            int end = rtStr.indexOf(']', start);
            if (end > start) {
                return ResourceLocation.tryParse(rtStr.substring(start, end).trim());
            }
        }
        int idx = rtStr.indexOf("texture[");
        if (idx >= 0) {
            int start = idx + "texture[".length();
            int comma = rtStr.indexOf(',', start);
            int bracket = rtStr.indexOf(']', start);
            int end = (comma >= 0 && (bracket < 0 || comma < bracket)) ? comma : bracket;
            if (end > start) {
                String loc = rtStr.substring(start, end).trim();
                if (loc.startsWith("Optional[") && loc.endsWith("]")) {
                    loc = loc.substring(9, loc.length() - 1).trim();
                }
                return ResourceLocation.tryParse(loc);
            }
        }
        return null;
    }

    private static final class VertexCollector implements VertexConsumer {
        final VertexFormat.Mode mode;
        private final List<float[]> vertices = new ArrayList<>(256);
        private boolean hasPending = false;
        private float x, y, z, r = 1f, g = 1f, b = 1f, a = 1f, u, v, nx = 0f, ny = 1f, nz = 0f;

        VertexCollector(VertexFormat.Mode mode) {
            this.mode = mode;
        }

        void flushPending() {
            if (hasPending) {
                vertices.add(new float[]{x, y, z, r, g, b, a, u, v, nx, ny, nz});
                r = g = b = a = 1f;
                nx = 0f; ny = 1f; nz = 0f;
                hasPending = false;
            }
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            flushPending();
            this.x = x;
            this.y = y;
            this.z = z;
            this.hasPending = true;
            return this;
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) { this.r = r / 255f; this.g = g / 255f; this.b = b / 255f; this.a = a / 255f; return this; }
        @Override public VertexConsumer setUv(float u, float v) { this.u = u; this.v = v; return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { this.nx = x; this.ny = y; this.nz = z; return this; }

        float[] toTriangleArray() {
            if (mode == VertexFormat.Mode.TRIANGLES) {
                int numTris = vertices.size() / 3;
                float[] out = new float[numTris * 3 * CapturedMesh.FLOATS_PER_VERTEX];
                int p = 0;
                for (int i = 0; i < numTris * 3; i++) {
                    System.arraycopy(vertices.get(i), 0, out, p, 12);
                    p += 12;
                }
                return out;
            }
            int numQuads = vertices.size() / 4;
            float[] out = new float[numQuads * 6 * CapturedMesh.FLOATS_PER_VERTEX];
            int p = 0;
            for (int q = 0; q < numQuads; q++) {
                float[] v0 = vertices.get(q * 4);
                float[] v1 = vertices.get(q * 4 + 1);
                float[] v2 = vertices.get(q * 4 + 2);
                float[] v3 = vertices.get(q * 4 + 3);
                System.arraycopy(v0, 0, out, p, 12); p += 12;
                System.arraycopy(v1, 0, out, p, 12); p += 12;
                System.arraycopy(v2, 0, out, p, 12); p += 12;
                System.arraycopy(v0, 0, out, p, 12); p += 12;
                System.arraycopy(v2, 0, out, p, 12); p += 12;
                System.arraycopy(v3, 0, out, p, 12); p += 12;
            }
            return out;
        }
    }
}
