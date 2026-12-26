package com.thormod.client;

import com.thormod.config.ThorConfig;
import com.thormod.item.WeaponType;
import com.thormod.network.Net;
import com.thormod.registry.ModRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Turns server messages into sound, particles, bolts and camera shake. */
public final class ClientHandlers {

    public static void phase(Net.PhaseSync msg) {
        ClientState.set(msg.entityId(), msg.phase(), msg.weapon());
    }

    public static void cooldown(Net.Cooldown msg) {
        ClientState.cooldown(msg.ability(), msg.ticks());
    }

    public static void effect(Net.Effect msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Vec3 pos = msg.pos();
        WeaponType w = msg.weapon();
        float p = w.power;

        switch (msg.type()) {
            case CHARGE_START -> {
                sound(pos, ModRegistry.SWING.get(), 1.0F, 1.0F);
                sound(pos, ModRegistry.CRACKLE.get(), 0.8F, 1.0F);
            }
            case THROW -> {
                ClientState.thrown(msg.sourceId());
                sound(pos, ModRegistry.THROW.get(), 1.2F, 1.1F);
            }
            case HIT -> {
                sound(pos, ModRegistry.STRIKE.get(), 0.7F, 1.3F / p);
                burst(level, ModRegistry.SPARK.get(), pos, (int) (16 * p), 0.45);
                LightningEffects.flash(pos, 1.0F * p, w);
                LightningEffects.wrap(msg.targets(), 14, w);
            }
            case THROW_IMPACT -> {
                sound(pos, ModRegistry.HAMMER_IMPACT.get(), 1.4F, 1.1F);
                LightningEffects.impact(pos, msg.radius(), w, false);
                burst(level, ModRegistry.SPARK.get(), pos, (int) (30 * p), 0.6);
                shake(pos, 0.5F * p, 8);
            }
            case RETURN -> sound(pos, ModRegistry.RETURNING.get(), 1.2F, 1.1F);
            case CATCH -> {
                ClientState.caught(msg.sourceId());
                sound(pos, ModRegistry.CATCH.get(), 0.9F, 1.0F);
                burst(level, ModRegistry.SPARK.get(), pos, (int) (10 * p), 0.25);
            }
            case LAUNCH -> {
                sound(pos, ModRegistry.LAUNCH.get(), 1.6F, 1.0F);
                sound(pos, ModRegistry.STRIKE.get(), 1.0F, 1.0F / p);
                LightningEffects.skyStrike(pos, 18 * p, w);
                LightningEffects.shockwave(pos, 3.5F * p, 14, w);
                dustRing(level, pos, 2.0, (int) (30 * p));
                shake(pos, 0.35F * p, 10);
            }
            case DIVE -> {
                sound(pos, ModRegistry.THUNDER.get(), 1.6F, 1.2F / p);
                LightningEffects.wrap(new int[]{msg.sourceId()}, 20, w);
            }
            case CHARGE_IMPACT, SLAM -> {
                boolean god = msg.type() == com.thormod.network.EffectType.SLAM;
                float r = msg.radius();
                sound(pos, ModRegistry.HAMMER_IMPACT.get(), 2.0F, 1.0F);
                sound(pos, ModRegistry.THUNDER.get(), god ? 4.0F : 2.0F, 1.0F);
                if (god) sound(pos, ModRegistry.SLAM.get(), 3.0F, 1.0F);
                LightningEffects.impact(pos, r, w, god);
                LightningEffects.wrap(msg.targets(), 24, w);
                debris(level, pos, r, (int) ((god ? 140 : 60) * p));
                dustRing(level, pos, r * 0.35, (int) ((god ? 80 : 35) * p));
                burst(level, ModRegistry.SPARK.get(), pos.add(0, 0.3, 0), (int) ((god ? 90 : 40) * p), 0.9);
                burst(level, ModRegistry.GLOW.get(), pos.add(0, 0.5, 0), (int) ((god ? 30 : 12) * p), 0.35);
                if (god) burst(level, ParticleTypes.EXPLOSION, pos.add(0, 1, 0), 6, 0.0);
                shake(pos, (god ? 1.6F : 0.8F) * p, god ? 24 : 12);
            }
        }
    }

    // ---- helpers ----

    public static void sound(Vec3 pos, SoundEvent event, float volume, float pitch) {
        ClientLevel level = Minecraft.getInstance().level;
        float v = volume * ThorConfig.SOUND_VOLUME.get().floatValue();
        if (level == null || v <= 0) return;
        level.playLocalSound(pos.x, pos.y, pos.z, event, SoundSource.PLAYERS, v,
                pitch * (0.95F + level.random.nextFloat() * 0.1F), false);
    }

    private static int scaled(int count) {
        return (int) (count * ThorConfig.PARTICLE_DENSITY.get());
    }

    private static void burst(ClientLevel level, ParticleOptions type, Vec3 pos, int count, double speed) {
        RandomSource r = level.random;
        for (int i = 0; i < scaled(count); i++) {
            level.addParticle(type, pos.x + r.nextGaussian() * 0.3, pos.y + r.nextGaussian() * 0.3,
                    pos.z + r.nextGaussian() * 0.3, r.nextGaussian() * speed * 0.5,
                    Math.abs(r.nextGaussian()) * speed * 0.6, r.nextGaussian() * speed * 0.5);
        }
    }

    private static void dustRing(ClientLevel level, Vec3 pos, double radius, int count) {
        int n = scaled(count);
        for (int i = 0; i < n; i++) {
            float a = Mth.TWO_PI * i / n;
            double cos = Mth.cos(a), sin = Mth.sin(a);
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.x + cos * radius, pos.y + 0.15,
                    pos.z + sin * radius, cos * 0.12, 0.015, sin * 0.12);
            level.addParticle(ParticleTypes.POOF, pos.x + cos * radius * 0.5, pos.y + 0.2,
                    pos.z + sin * radius * 0.5, cos * 0.5, 0.05, sin * 0.5);
        }
    }

    /** Fragments of whatever is underfoot. Visual only: no block changes. */
    private static void debris(ClientLevel level, Vec3 pos, float radius, int count) {
        RandomSource r = level.random;
        for (int i = 0; i < scaled(count); i++) {
            double x = pos.x + (r.nextDouble() - 0.5) * radius;
            double z = pos.z + (r.nextDouble() - 0.5) * radius;
            BlockState state = level.getBlockState(BlockPos.containing(x, pos.y - 0.4, z));
            if (state.isAir()) continue;
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), x, pos.y + 0.2, z,
                    (x - pos.x) * 0.6, 1.0 + r.nextDouble(), (z - pos.z) * 0.6);
        }
    }

    private static void shake(Vec3 at, float strength, int ticks) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        float falloff = (float) Math.max(0, 1 - player.position().distanceTo(at) / 40.0);
        ClientState.shake(strength * falloff, ticks);
    }
}
