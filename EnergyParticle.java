package com.thormod.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/** Full-bright electric spark, or a larger soft glow mote. */
public class EnergyParticle extends TextureSheetParticle {
    private final SpriteSet sprites;

    private EnergyParticle(ClientLevel level, double x, double y, double z, double dx, double dy, double dz,
                           SpriteSet sprites, boolean glow) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.xd = dx;
        this.yd = dy;
        this.zd = dz;
        this.friction = glow ? 0.9F : 0.82F;
        this.gravity = glow ? -0.04F : 0.25F;
        this.hasPhysics = false;
        this.lifetime = (glow ? 14 : 5) + random.nextInt(glow ? 12 : 8);
        this.quadSize = glow ? 0.22F + random.nextFloat() * 0.15F : 0.07F + random.nextFloat() * 0.07F;
        setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        if (!removed) {
            setSpriteFromAge(sprites);
            alpha = 1.0F - (float) age / (lifetime + 1);
        }
    }

    @Override
    protected int getLightColor(float partial) {
        return 0xF000F0;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public record Provider(SpriteSet sprites, boolean glow) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double dx, double dy, double dz) {
            return new EnergyParticle(level, x, y, z, dx, dy, dz, sprites, glow);
        }
    }
}
