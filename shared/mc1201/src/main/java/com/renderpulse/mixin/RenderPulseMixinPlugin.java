package com.renderpulse.mixin;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Only enables EmbeddiumChunkMixin when Embeddium/Sodium is present in the modpack.
 */
public class RenderPulseMixinPlugin implements IMixinConfigPlugin {

    private boolean embeddiumPresent;
    private boolean embeddiumChunkRendererPresent;
    private boolean oculusShadowPresent;
    private boolean xaeroMinimapPresent;
    private boolean externalHudCachePresent;
    private boolean externalParticleRendererPresent;

    @Override
    public void onLoad(String mixinPackage) {
        ClassLoader cl = getClass().getClassLoader();
        embeddiumPresent = cl.getResource("me/jellysquid/mods/sodium/client/render/chunk/RenderSectionManager.class") != null;
        embeddiumChunkRendererPresent = cl.getResource("me/jellysquid/mods/sodium/client/render/chunk/DefaultChunkRenderer.class") != null;
        oculusShadowPresent = cl.getResource("net/irisshaders/iris/shadows/ShadowRenderer.class") != null;
        xaeroMinimapPresent = cl.getResource("xaero/common/events/ClientEvents.class") != null;
        externalHudCachePresent = cl.getResource("me/decce/gnetum/Gnetum.class") != null
                || cl.getResource("gnetum.mixins.json") != null
                || cl.getResource("gnetum.neoforge.mixins.json") != null
                || cl.getResource("gnetum.fabric.mixins.json") != null
                || cl.getResource("dev/tr7zw/exordium/ExordiumMod.class") != null
                || cl.getResource("exordium.mixins.json") != null;
        externalParticleRendererPresent = cl.getResource("com/moepus/flerovium/MixinPlugin.class") != null
                || cl.getResource("flerovium.mixins.json") != null;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (externalHudCachePresent && (
                mixinClassName.endsWith("ForgeGuiCacheMixin")
                        || mixinClassName.endsWith("ForgeGuiCacheTailMixin")
                        || mixinClassName.endsWith("GuiCacheMixin")
                        || mixinClassName.endsWith("GuiCacheTailMixin")
                        || mixinClassName.endsWith("GlStateManagerBlendMixin")
                        || mixinClassName.endsWith("XaeroWaypointsPassthroughMixin")
        )) {
            return false;
        }
        if (externalParticleRendererPresent && (
                mixinClassName.endsWith("SingleQuadParticleMixin")
                        || mixinClassName.endsWith("ForgeParticleRenderMixin")
                        || mixinClassName.endsWith("NeoForgeParticleRenderMixin")
                        || mixinClassName.endsWith("ParticleAccessor")
        )) {
            return false;
        }
        if (mixinClassName.endsWith("EmbeddiumChunkMixin")) {
            return embeddiumPresent;
        }
        if (mixinClassName.endsWith("EmbeddiumHiZMixin")) {
            return embeddiumChunkRendererPresent;
        }
        if (mixinClassName.endsWith("OculusShadowRendererMixin")) {
            return oculusShadowPresent;
        }
        if (mixinClassName.endsWith("XaeroWaypointsPassthroughMixin")) {
            return xaeroMinimapPresent;
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
