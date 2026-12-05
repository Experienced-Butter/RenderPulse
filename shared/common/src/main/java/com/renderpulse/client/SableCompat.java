package com.renderpulse.client;

import com.renderpulse.platform.RenderPulsePlatform;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Zero-dependency MethodHandle bridge to Sable (dev.ryanhcode.sable.Sable.HELPER).
 * Allows exact SubLevel / PlotGrid detection for Create: Aeronautics 1.21.1+ airships
 * without sacrificing overworld Chunk Hi-Z occlusion performance.
 */
public final class SableCompat {

    private static volatile boolean initialized = false;
    private static boolean available = false;
    private static Object helperInstance = null;
    private static MethodHandle isInPlotGridHandle = null;
    private static MethodHandle getContainingBeHandle = null;
    private static MethodHandle getContainingEntityHandle = null;

    private SableCompat() {}

    private static void ensureInit() {
        if (initialized) return;
        initialized = true;
        if (!RenderPulsePlatform.isModLoaded("sable")) {
            return;
        }
        try {
            Class<?> sableCls = Class.forName("dev.ryanhcode.sable.Sable");
            Field helperField = sableCls.getField("HELPER");
            Object helper = helperField.get(null);
            if (helper == null) {
                return;
            }
            Class<?> helperCls = helper.getClass();
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();

            Method plotMethod = null;
            Method beMethod = null;
            Method entMethod = null;
            for (Method m : helperCls.getMethods()) {
                String name = m.getName();
                Class<?>[] params = m.getParameterTypes();
                if ("isInPlotGrid".equals(name) && params.length == 3
                        && params[1] == int.class && params[2] == int.class) {
                    plotMethod = m;
                } else if ("getContainingClient".equals(name) && params.length == 1) {
                    String pn = params[0].getName();
                    if (pn.endsWith(".BlockEntity") || pn.equals("net.minecraft.world.level.block.entity.BlockEntity")) {
                        beMethod = m;
                    } else if (pn.endsWith(".Entity") || pn.equals("net.minecraft.world.entity.Entity")) {
                        entMethod = m;
                    }
                }
            }

            helperInstance = helper;
            if (plotMethod != null) {
                isInPlotGridHandle = lookup.unreflect(plotMethod).bindTo(helper);
            }
            if (beMethod != null) {
                getContainingBeHandle = lookup.unreflect(beMethod).bindTo(helper);
            }
            if (entMethod != null) {
                getContainingEntityHandle = lookup.unreflect(entMethod).bindTo(helper);
            }
            available = (isInPlotGridHandle != null || getContainingBeHandle != null);
            if (available) {
                RenderPulsePlatform.LOGGER.info(
                        "Connected to Sable SubLevel API (plotGrid={}, beHook={}, entityHook={}); overworld Chunk Hi-Z remains active.",
                        isInPlotGridHandle != null, getContainingBeHandle != null, getContainingEntityHandle != null
                );
            }
        } catch (Throwable t) {
            RenderPulsePlatform.LOGGER.warn("Sable detected but API bridge fallback active: {}", t.toString());
            available = false;
        }
    }

    public static boolean isAvailable() {
        if (!initialized) ensureInit();
        return available;
    }

    public static boolean isInPlotGrid(Object level, int chunkX, int chunkZ) {
        if (!initialized) ensureInit();
        MethodHandle h = isInPlotGridHandle;
        if (h == null || level == null) return false;
        try {
            return (boolean) h.invoke(level, chunkX, chunkZ);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isBlockEntityInSubLevel(Object blockEntity) {
        if (!initialized) ensureInit();
        MethodHandle h = getContainingBeHandle;
        if (h == null || blockEntity == null) return false;
        try {
            return h.invoke(blockEntity) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isEntityInSubLevel(Object entity) {
        if (!initialized) ensureInit();
        MethodHandle h = getContainingEntityHandle;
        if (h == null || entity == null) return false;
        try {
            return h.invoke(entity) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
