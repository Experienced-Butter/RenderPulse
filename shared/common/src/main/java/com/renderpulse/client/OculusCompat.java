package com.renderpulse.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Zero-overhead MethodHandle bridge to Oculus / Iris Shadow Pass & Shader Pack state.
 */
public final class OculusCompat {

    private static final String[] PATH_TRACING_SHADER_TOKENS = {
            "itrp", "iterationrp", "iteration_rp", "iteration-rp",
            "ptgi", "sundial", "rethinking", "voxel", "eclipse",
            "apollo", "kappa", "molly", "shrimple", "seus_pt",
            "continuum rt", "continuum_rt", "nostalgiavx", "nostalgia vx", "nostalgia_vx",
            "pathtrac", "path_trac", "path-trac"
    };

    private static boolean initialized = false;
    private static MethodHandle areShadowsHandle = null;
    private static MethodHandle isShaderPackHandle = null;
    private static MethodHandle currentPackNameHandle = null;
    private static String cachedPackName = null;
    private static boolean cachedPathTracingShader = false;

    private OculusCompat() {}

    private static void ensureInit() {
        if (initialized) return;
        initialized = true;
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();

        for (String clsName : new String[]{
                "net.irisshaders.iris.shadows.ShadowRenderingState",
                "net.coderbot.iris.shadows.ShadowRenderingState"
        }) {
            try {
                Class<?> cls = Class.forName(clsName);
                Method m = cls.getMethod("areShadowsCurrentlyBeingRendered");
                areShadowsHandle = lookup.unreflect(m).asType(MethodType.methodType(boolean.class));
                break;
            } catch (Throwable ignored) {}
        }

        for (String apiName : new String[]{
                "net.irisshaders.iris.api.v0.IrisApi",
                "net.coderbot.iris.api.v0.IrisApi"
        }) {
            try {
                Class<?> api = Class.forName(apiName);
                Object inst = api.getMethod("getInstance").invoke(null);
                if (inst != null) {
                    Method m = api.getMethod("isShaderPackInUse");
                    isShaderPackHandle = lookup.unreflect(m).bindTo(inst).asType(MethodType.methodType(boolean.class));
                    if (areShadowsHandle == null) {
                        try {
                            Method sm = api.getMethod("isRenderingShadowPass");
                            areShadowsHandle = lookup.unreflect(sm).bindTo(inst).asType(MethodType.methodType(boolean.class));
                        } catch (Throwable ignored) {}
                    }
                    break;
                }
            } catch (Throwable ignored) {}
        }

        for (String irisClsName : new String[]{
                "net.irisshaders.iris.Iris",
                "net.coderbot.iris.Iris"
        }) {
            try {
                Class<?> irisCls = Class.forName(irisClsName);
                Method m = irisCls.getMethod("getCurrentPackName");
                currentPackNameHandle = lookup.unreflect(m).asType(MethodType.methodType(String.class));
                break;
            } catch (Throwable ignored) {}
        }
    }

    public static boolean isRenderingShadows() {
        if (!initialized) ensureInit();
        if (areShadowsHandle == null) return false;
        try {
            return (boolean) areShadowsHandle.invokeExact();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isShaderPackInUse() {
        if (!initialized) ensureInit();
        if (isShaderPackHandle == null) return false;
        try {
            return (boolean) isShaderPackHandle.invokeExact();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String getCurrentShaderPackName() {
        if (!initialized) ensureInit();
        if (currentPackNameHandle == null) return "";
        try {
            String name = (String) currentPackNameHandle.invokeExact();
            return name != null ? name : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    /**
     * Detects path-tracing / voxel-GI / heavy compute shader packs (e.g. IterationRP, Eclipse,
     * Sundial, Rethinking Voxels, SEUS PTGI) where 1-frame chunk edge culling during camera
     * rotation can leak sky radiance into temporal GI buffers.
     */
    public static boolean isPathTracingOrVoxelGiShader() {
        if (!isShaderPackInUse()) return false;
        String name = getCurrentShaderPackName();
        if (name.equals(cachedPackName)) {
            return cachedPathTracingShader;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        boolean matched = false;
        for (String token : PATH_TRACING_SHADER_TOKENS) {
            if (lower.contains(token)) {
                matched = true;
                break;
            }
        }
        cachedPackName = name;
        cachedPathTracingShader = matched;
        return matched;
    }
}
