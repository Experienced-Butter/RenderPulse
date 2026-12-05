package com.renderpulse.client;

/**
 * Tracks active LevelRenderer.renderLevel() nesting depth so recursive passes
 * (e.g. Immersive Portals, mirror/camera reflections, ReplayMod/SecurityCraft sub-renders)
 * never corrupt the primary view's Hi-Z, BER VBO Cache, Instancing, or Culling state.
 */
public final class RenderPassContext {

    private static int levelRenderDepth = 0;

    private RenderPassContext() {}

    /**
     * Enters a LevelRenderer.renderLevel() pass.
     * @return true only for the outermost non-portal primary world render pass.
     */
    public static boolean enterLevelRender() {
        levelRenderDepth++;
        return levelRenderDepth == 1 && !ImmersivePortalsCompat.isRenderingPortal();
    }

    /**
     * Exits a LevelRenderer.renderLevel() pass.
     * @return true only when returning from the outermost non-portal primary world render pass.
     */
    public static boolean exitLevelRender() {
        boolean wasPrimary = (levelRenderDepth == 1) && !ImmersivePortalsCompat.isRenderingPortal();
        if (levelRenderDepth > 0) {
            levelRenderDepth--;
        }
        return wasPrimary;
    }

    /**
     * Safety reset called at GameRenderer.render() RETURN in case an exception unwound renderLevel.
     */
    public static void resetLevelRenderDepth() {
        levelRenderDepth = 0;
    }

    public static boolean isNestedOrPortalPass() {
        return levelRenderDepth > 1 || ImmersivePortalsCompat.isRenderingPortal();
    }
}
