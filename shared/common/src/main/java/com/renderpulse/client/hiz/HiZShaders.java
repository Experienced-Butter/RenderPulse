package com.renderpulse.client.hiz;

/**
 * OpenGL 4.3+ Compute Shaders for conservative Hi-Z depth pyramid generation
 * and GPU-driven AABB occlusion culling.
 */
public final class HiZShaders {

    private HiZShaders() {}

    public static final String MIP0_COMP = """
            #version 430 core
            layout(local_size_x = 8, local_size_y = 8, local_size_z = 1) in;

            uniform sampler2D uDepthTex;
            uniform ivec2 uDepthSize;
            uniform int uHizSize;
            layout(r32f, binding = 0) writeonly uniform image2D uOutMip;

            void main() {
                ivec2 gid = ivec2(gl_GlobalInvocationID.xy);
                if (gid.x >= uHizSize || gid.y >= uHizSize) return;

                int x0 = int(floor(float(gid.x) * float(uDepthSize.x) / float(uHizSize)));
                int y0 = int(floor(float(gid.y) * float(uDepthSize.y) / float(uHizSize)));
                int x1 = int(ceil(float(gid.x + 1) * float(uDepthSize.x) / float(uHizSize))) - 1;
                int y1 = int(ceil(float(gid.y + 1) * float(uDepthSize.y) / float(uHizSize))) - 1;

                x0 = clamp(x0, 0, uDepthSize.x - 1);
                y0 = clamp(y0, 0, uDepthSize.y - 1);
                x1 = clamp(max(x0, x1), x0, min(uDepthSize.x - 1, x0 + 15));
                y1 = clamp(max(y0, y1), y0, min(uDepthSize.y - 1, y0 + 15));

                float maxD = 0.0;
                for (int y = y0; y <= y1; y++) {
                    for (int x = x0; x <= x1; x++) {
                        float d = texelFetch(uDepthTex, ivec2(x, y), 0).r;
                        maxD = max(maxD, d);
                    }
                }
                imageStore(uOutMip, gid, vec4(maxD, 0.0, 0.0, 0.0));
            }
            """;

    public static final String DOWNSAMPLE_COMP = """
            #version 430 core
            layout(local_size_x = 8, local_size_y = 8, local_size_z = 1) in;

            layout(r32f, binding = 0) readonly uniform image2D uSrcMip;
            layout(r32f, binding = 1) writeonly uniform image2D uDstMip;
            uniform int uDstSize;

            void main() {
                ivec2 gid = ivec2(gl_GlobalInvocationID.xy);
                if (gid.x >= uDstSize || gid.y >= uDstSize) return;

                ivec2 p = gid * 2;
                float d00 = imageLoad(uSrcMip, p).r;
                float d10 = imageLoad(uSrcMip, p + ivec2(1, 0)).r;
                float d01 = imageLoad(uSrcMip, p + ivec2(0, 1)).r;
                float d11 = imageLoad(uSrcMip, p + ivec2(1, 1)).r;
                float maxD = max(max(d00, d10), max(d01, d11));
                imageStore(uDstMip, gid, vec4(maxD, 0.0, 0.0, 0.0));
            }
            """;

    public static final String OCCLUSION_COMP = """
            #version 430 core
            layout(local_size_x = 64, local_size_y = 1, local_size_z = 1) in;

            layout(std430, binding = 0) readonly buffer AabbBuf {
                vec4 aabbs[];
            };
            layout(std430, binding = 1) writeonly buffer VisBuf {
                uint vis[];
            };

            uniform sampler2D uHizTex;
            uniform mat4 uViewProj;
            uniform int uCount;
            uniform int uInBase;
            uniform int uOutBase;
            uniform int uHizSize;
            uniform int uMaxMip;

            void main() {
                int id = int(gl_GlobalInvocationID.x);
                if (id >= uCount) return;

                int idx = (uInBase + id) * 2;
                vec3 bmin = aabbs[idx].xyz;
                vec3 bmax = aabbs[idx + 1].xyz;

                // Camera inside expanded AABB -> always visible
                if (all(lessThanEqual(bmin, vec3(0.0))) && all(greaterThanEqual(bmax, vec3(0.0)))) {
                    vis[uOutBase + id] = 1u;
                    return;
                }

                vec2 minUv = vec2(2.0);
                vec2 maxUv = vec2(-1.0);
                float minZ = 1.0;

                for (int c = 0; c < 8; c++) {
                    vec3 corner = vec3(
                        ((c & 1) != 0) ? bmax.x : bmin.x,
                        ((c & 2) != 0) ? bmax.y : bmin.y,
                        ((c & 4) != 0) ? bmax.z : bmin.z
                    );
                    vec4 clip = uViewProj * vec4(corner, 1.0);
                    if (clip.w <= 0.35) {
                        vis[uOutBase + id] = 1u;
                        return;
                    }
                    vec3 ndc = clip.xyz / clip.w;
                    vec2 uv = ndc.xy * 0.5 + 0.5;
                    float z = ndc.z * 0.5 + 0.5;
                    minUv = min(minUv, uv);
                    maxUv = max(maxUv, uv);
                    minZ = min(minZ, z);
                }

                if (maxUv.x < 0.0 || minUv.x > 1.0 || maxUv.y < 0.0 || minUv.y > 1.0) {
                    vis[uOutBase + id] = 1u;
                    return;
                }
                if (minUv.x < 0.03 || maxUv.x > 0.97 || minUv.y < 0.03 || maxUv.y > 0.97) {
                    vis[uOutBase + id] = 1u;
                    return;
                }

                minUv = clamp(minUv, vec2(0.0), vec2(1.0));
                maxUv = clamp(maxUv, vec2(0.0), vec2(1.0));

                vec2 rectSize = (maxUv - minUv) * float(uHizSize);
                float maxDim = max(rectSize.x, rectSize.y);
                float mip = clamp(ceil(log2(max(maxDim, 1.0))), 0.0, float(uMaxMip));

                float d00 = textureLod(uHizTex, minUv, mip).r;
                float d10 = textureLod(uHizTex, vec2(maxUv.x, minUv.y), mip).r;
                float d01 = textureLod(uHizTex, vec2(minUv.x, maxUv.y), mip).r;
                float d11 = textureLod(uHizTex, maxUv, mip).r;
                float maxHiz = max(max(d00, d10), max(d01, d11));

                vis[uOutBase + id] = (minZ <= maxHiz + 0.0012) ? 1u : 0u;
            }
            """;
}
