package com.thormod.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** SERVER values are gameplay (synced to clients). CLIENT values are looks, sound and input. */
public final class ThorConfig {
    public static final ForgeConfigSpec SERVER_SPEC;
    public static final ForgeConfigSpec CLIENT_SPEC;

    public static final Stats MJOLNIR;
    public static final ForgeConfigSpec.BooleanValue BLOCK_DAMAGE;
    public static final ForgeConfigSpec.IntValue REGEN_SECONDS;

    public static final ForgeConfigSpec.DoubleValue LIGHTNING_INTENSITY;
    public static final ForgeConfigSpec.DoubleValue PARTICLE_DENSITY;
    public static final ForgeConfigSpec.DoubleValue CAMERA_SHAKE;
    public static final ForgeConfigSpec.DoubleValue SOUND_VOLUME;
    public static final ForgeConfigSpec.IntValue DOUBLE_TAP_TICKS;

    static {
        ForgeConfigSpec.Builder s = new ForgeConfigSpec.Builder();
        MJOLNIR = new Stats(s, "mjolnir",
                12, 24, 10, 5.0, 8.0, 1.2,
                60, 30, 240, 200, 1.4, 40, 1.9, 2000);
        BLOCK_DAMAGE = s.comment("Let impacts break weak blocks").define("blockDamage", false);
        REGEN_SECONDS = s.comment("Seconds to regrow after a lethal hit").defineInRange("regenSeconds", 20, 5, 120);
        SERVER_SPEC = s.build();

        ForgeConfigSpec.Builder c = new ForgeConfigSpec.Builder();
        LIGHTNING_INTENSITY = c.defineInRange("lightningIntensity", 1.0, 0.0, 2.0);
        PARTICLE_DENSITY = c.defineInRange("particleDensity", 1.0, 0.0, 2.0);
        CAMERA_SHAKE = c.defineInRange("cameraShake", 1.0, 0.0, 2.0);
        SOUND_VOLUME = c.defineInRange("soundVolume", 1.0, 0.0, 2.0);
        DOUBLE_TAP_TICKS = c.comment("Ticks allowed between two jump presses")
                .defineInRange("doubleTapTicks", 7, 3, 20);
        CLIENT_SPEC = c.build();
    }

    public static final class Stats {
        public final ForgeConfigSpec.DoubleValue chargeDamage, slamDamage, throwDamage,
                chargeRadius, slamRadius, knockback, launchStrength, throwSpeed;
        public final ForgeConfigSpec.IntValue chargeCooldown, throwCooldown, flightCooldown,
                flightDuration, throwDistance, durability;

        private Stats(ForgeConfigSpec.Builder b, String name, double cd, double sd, double td,
                      double cr, double sr, double kb, int ccd, int tcd, int fcd, int dur,
                      double launch, int dist, double speed, int durab) {
            b.push(name);
            chargeDamage = b.defineInRange("chargeDamage", cd, 0, 1000);
            slamDamage = b.defineInRange("slamDamage", sd, 0, 1000);
            throwDamage = b.defineInRange("throwDamage", td, 0, 1000);
            chargeRadius = b.defineInRange("chargeRadius", cr, 1, 24);
            slamRadius = b.defineInRange("slamRadius", sr, 1, 32);
            knockback = b.defineInRange("knockback", kb, 0, 8);
            chargeCooldown = b.comment("Ticks").defineInRange("chargeCooldown", ccd, 0, 72000);
            throwCooldown = b.defineInRange("throwCooldown", tcd, 0, 72000);
            flightCooldown = b.defineInRange("flightCooldown", fcd, 0, 72000);
            flightDuration = b.comment("Flight ticks before the automatic dive")
                    .defineInRange("cruiseTicks", dur, 40, 1200);
            launchStrength = b.defineInRange("launchStrength", launch, 0.4, 3.0);
            throwDistance = b.defineInRange("throwDistance", dist, 8, 96);
            throwSpeed = b.defineInRange("throwSpeed", speed, 0.5, 4.0);
            durability = b.defineInRange("durability", durab, 1, 100000);
            b.pop();
        }
    }
}
