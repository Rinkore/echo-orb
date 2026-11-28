package com.echobounce.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/** Short-lived luminous motes and expanding billboard wavefronts. */
final class EchoOrbParticle extends TextureSheetParticle {
    private final boolean wave;
    private final float initialSize;

    private EchoOrbParticle(ClientLevel level, double x, double y, double z,
                            double vx, double vy, double vz, SpriteSet sprites, boolean wave) {
        super(level, x, y, z);
        this.wave = wave;
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        this.hasPhysics = false;
        this.friction = 0.9f;
        this.lifetime = wave ? 13 : 9 + this.random.nextInt(7);
        this.initialSize = wave ? 0.13f : 0.032f + this.random.nextFloat() * 0.027f;
        this.quadSize = initialSize;
        this.setAlpha(wave ? 0.78f : 0.93f);
        this.pickSprite(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        float remaining = 1.0f - Mth.clamp((float) this.age / this.lifetime, 0.0f, 1.0f);
        this.setAlpha((wave ? 0.78f : 0.93f) * remaining * remaining);
    }

    @Override
    public float getQuadSize(float partialTick) {
        float progress = Mth.clamp((this.age + partialTick) / this.lifetime, 0.0f, 1.0f);
        return wave ? initialSize + 0.48f * progress : initialSize * (1.0f - 0.58f * progress);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return LightTexture.FULL_BRIGHT;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    static final class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        private final boolean wave;

        Provider(SpriteSet sprites, boolean wave) {
            this.sprites = sprites;
            this.wave = wave;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new EchoOrbParticle(level, x, y, z, vx, vy, vz, sprites, wave);
        }
    }
}
