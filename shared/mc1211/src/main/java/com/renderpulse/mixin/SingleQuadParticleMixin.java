package com.renderpulse.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.renderpulse.client.particle.GpuParticleRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures SingleQuadParticle instances at priority 900 (before Embeddium's CPU vertex writer)
 * and redirects them into RenderPulse's GPU-driven instanced particle pipeline.
 */
@Mixin(value = SingleQuadParticle.class, priority = 900)
public abstract class SingleQuadParticleMixin {

    @Shadow
    public abstract float getQuadSize(float scaleFactor);

    @Shadow
    protected abstract float getU0();

    @Shadow
    protected abstract float getU1();

    @Shadow
    protected abstract float getV0();

    @Shadow
    protected abstract float getV1();

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void renderpulse$onRenderQuadParticle(VertexConsumer buffer, Camera camera, float partialTick, CallbackInfo ci) {
        if (!GpuParticleRenderer.isCapturing()) {
            return;
        }
        if (((SingleQuadParticle) (Object) this).getFacingCameraMode() != SingleQuadParticle.FacingCameraMode.LOOKAT_XYZ) {
            return;
        }

        Particle self = (Particle) (Object) this;
        ParticleRenderType rt = self.getRenderType();
        if (rt != ParticleRenderType.PARTICLE_SHEET_OPAQUE
                && rt != ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT
                && rt != ParticleRenderType.PARTICLE_SHEET_LIT) {
            return;
        }

        ParticleAccessor acc = (ParticleAccessor) this;
        Vec3 camPos = camera.getPosition();
        float rx = (float) (Mth.lerp(partialTick, acc.renderpulse$getXo(), acc.renderpulse$getX()) - camPos.x);
        float ry = (float) (Mth.lerp(partialTick, acc.renderpulse$getYo(), acc.renderpulse$getY()) - camPos.y);
        float rz = (float) (Mth.lerp(partialTick, acc.renderpulse$getZo(), acc.renderpulse$getZ()) - camPos.z);

        float curRoll = acc.renderpulse$getRoll();
        float roll = (curRoll == 0.0f) ? 0.0f : Mth.lerp(partialTick, acc.renderpulse$getORoll(), curRoll);
        float size = this.getQuadSize(partialTick);
        int light = (rt == ParticleRenderType.PARTICLE_SHEET_LIT)
                ? 0x00F000F0
                : acc.renderpulse$invokeGetLightColor(partialTick);

        GpuParticleRenderer.submit(
                rt,
                rx, ry, rz, size,
                this.getU0(), this.getV0(), this.getU1(), this.getV1(),
                acc.renderpulse$getRCol(), acc.renderpulse$getGCol(), acc.renderpulse$getBCol(), acc.renderpulse$getAlpha(),
                roll, light
        );
        ci.cancel();
    }
}
