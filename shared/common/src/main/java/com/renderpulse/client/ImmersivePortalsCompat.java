package com.renderpulse.client;

import com.renderpulse.platform.RenderPulsePlatform;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;

/**
 * Zero-dependency MethodHandle bridge to Immersive Portals' PortalRendering.isRendering().
 * Used to bypass main-view Hi-Z, BER VBO caching, instancing, and FSR upscaling during
 * recursive portal renderLevel passes.
 */
public final class ImmersivePortalsCompat {

    private static volatile boolean initialized = false;
    private static MethodHandle isRenderingHandle = null;

    private ImmersivePortalsCompat() {}

    private static synchronized void ensureInit() {
        if (initialized) return;
        try {
            if (!RenderPulsePlatform.isImmersivePortalsPresent()) {
                return;
            }
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            for (String clsName : new String[]{
                    "qouteall.imm_ptl.core.render.context_management.PortalRendering",
                    "com.qouteall.immersive_portals.render.context_management.PortalRendering"
            }) {
                try {
                    Class<?> cls = Class.forName(clsName);
                    Method m = cls.getMethod("isRendering");
                    isRenderingHandle = lookup.unreflect(m).asType(MethodType.methodType(boolean.class));
                    break;
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {
            isRenderingHandle = null;
        } finally {
            initialized = true;
        }
    }

    public static boolean isRenderingPortal() {
        if (!initialized) ensureInit();
        MethodHandle h = isRenderingHandle;
        if (h == null) return false;
        try {
            return (boolean) h.invokeExact();
        } catch (Throwable ignored) {
            return false;
        }
    }
}
