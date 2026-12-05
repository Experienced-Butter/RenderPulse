package com.renderpulse.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;

/**
 * Zero-overhead MethodHandle bridge to Oculus / Iris Shadow Pass & Shader Pack state.
 */
public final class OculusCompat {

    private static boolean initialized = false;
    private static MethodHandle areShadowsHandle = null;
    private static MethodHandle isShaderPackHandle = null;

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
}
