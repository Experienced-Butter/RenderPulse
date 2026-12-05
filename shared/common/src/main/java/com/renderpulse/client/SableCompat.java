package com.renderpulse.client;

import com.renderpulse.platform.RenderPulsePlatform;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Zero-dependency MethodHandle bridge to Sable (dev.ryanhcode.sable.Sable.HELPER).
 * Allows exact SubLevel / PlotGrid detection for Create: Aeronautics 1.21.1+ airships
 * across Forge, NeoForge, and Fabric (Intermediary-safe class matching) without
 * sacrificing overworld Chunk Hi-Z occlusion performance.
 */
public final class SableCompat {

    private static volatile boolean initialized = false;
    private static boolean available = false;
    private static MethodHandle isInPlotGridHandle = null;
    private static MethodHandle getContainingBeHandle = null;
    private static MethodHandle getContainingEntityHandle = null;
    private static MethodHandle getTrackingEntityHandle = null;

    private SableCompat() {}

    private static synchronized void ensureInit() {
        if (initialized) return;
        try {
            if (!RenderPulsePlatform.isModLoaded("sable")) {
                return;
            }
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
            Method trackEntMethod = null;
            for (Method m : helperCls.getMethods()) {
                String name = m.getName();
                Class<?>[] params = m.getParameterTypes();
                if ("isInPlotGrid".equals(name) && params.length == 3
                        && params[0].isAssignableFrom(Level.class)
                        && params[1] == int.class && params[2] == int.class) {
                    plotMethod = m;
                } else if ("getContainingClient".equals(name) && params.length == 1) {
                    if (BlockEntity.class.isAssignableFrom(params[0])) {
                        beMethod = m;
                    } else if (Entity.class.isAssignableFrom(params[0])) {
                        entMethod = m;
                    }
                } else if ("getTrackingOrVehicleSubLevel".equals(name) && params.length == 1
                        && Entity.class.isAssignableFrom(params[0])) {
                    trackEntMethod = m;
                }
            }

            if (plotMethod != null) {
                isInPlotGridHandle = lookup.unreflect(plotMethod).bindTo(helper);
            }
            if (beMethod != null) {
                getContainingBeHandle = lookup.unreflect(beMethod).bindTo(helper);
            }
            if (entMethod != null) {
                getContainingEntityHandle = lookup.unreflect(entMethod).bindTo(helper);
            }
            if (trackEntMethod != null) {
                getTrackingEntityHandle = lookup.unreflect(trackEntMethod).bindTo(helper);
            }
            available = (isInPlotGridHandle != null || getContainingBeHandle != null);
            if (available) {
                RenderPulsePlatform.LOGGER.info(
                        "Connected to Sable SubLevel API (plotGrid={}, beHook={}, entityHook={}, trackingHook={}); overworld Chunk Hi-Z remains active.",
                        isInPlotGridHandle != null, getContainingBeHandle != null,
                        getContainingEntityHandle != null, getTrackingEntityHandle != null
                );
            }
        } catch (Throwable t) {
            RenderPulsePlatform.LOGGER.warn("Sable detected but API bridge fallback active: {}", t.toString());
            available = false;
        } finally {
            initialized = true;
        }
    }

    public static boolean isAvailable() {
        if (!initialized) ensureInit();
        return available;
    }

    public static boolean hasPlotGridCheck() {
        if (!initialized) ensureInit();
        return isInPlotGridHandle != null;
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
        if (entity == null) return false;
        MethodHandle h = getContainingEntityHandle;
        if (h != null) {
            try {
                if (h.invoke(entity) != null) return true;
            } catch (Throwable ignored) {}
        }
        MethodHandle th = getTrackingEntityHandle;
        if (th != null) {
            try {
                if (th.invoke(entity) != null) return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }
}
