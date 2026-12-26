package com.thormod.deadpool;

import com.thormod.ThorMod;
import com.thormod.combat.AbilityManager;
import com.thormod.config.ThorConfig;
import com.thormod.network.Net;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Vindicator;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Server side of the healing factor. All state lives in the player's saved data, so it survives
 * relogging and server restarts.
 */
@Mod.EventBusSubscriber(modid = ThorMod.ID)
public final class DeadpoolManager {
    private static final String POWERS = "thormod.deadpool";
    private static final String INJURY = "thormod.injury";
    private static final String LEFT = "thormod.injuryLeft";
    private static final String TOTAL = "thormod.injuryTotal";

    public static boolean hasPowers(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getBoolean(POWERS);
    }

    public static Injury injury(ServerPlayer p) {
        return Injury.byOrdinal(p.getPersistentData().getInt(INJURY));
    }

    public static boolean toggle(ServerPlayer p) {
        CompoundTag data = p.getPersistentData();
        CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
        boolean now = !persisted.getBoolean(POWERS);
        persisted.putBoolean(POWERS, now);
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        if (!now) heal(p);
        sync(p, false, 0, 0);
        p.displayClientMessage(Component.translatable(now
                ? "message.thormod.deadpool.on" : "message.thormod.deadpool.off"), true);
        return now;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !hasPowers(p)) return;
        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return; // /kill and the void still work

        event.setCanceled(true);
        p.setHealth(Math.max(2, p.getMaxHealth() * 0.3F));
        p.clearFire();
        p.removeEffect(MobEffects.POISON);
        p.removeEffect(MobEffects.WITHER);

        Injury kind = classify(source);
        int ticks = ThorConfig.REGEN_SECONDS.get() * 20;
        CompoundTag data = p.getPersistentData();
        data.putInt(INJURY, kind.ordinal());
        data.putInt(LEFT, ticks);
        data.putInt(TOTAL, ticks);
        AbilityManager.interrupt(p);
        p.stopRiding();
        p.stopUsingItem();
        p.setSprinting(false);
        if (kind.crawls) p.setForcedPose(Pose.SWIMMING);
        for (Mob mob : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(32))) {
            if (mob.getTarget() == p) mob.setTarget(null);
        }

        Entity attacker = source.getEntity();
        float dx = 0, dz = 0;
        if (attacker != null && attacker != p) {
            double x = attacker.getX() - p.getX(), z = attacker.getZ() - p.getZ();
            double length = Math.sqrt(x * x + z * z);
            if (length > 1.0E-3) {
                dx = (float) (x / length);
                dz = (float) (z / length);
            }
        }
        sync(p, true, dx, dz);
    }

    private static Injury classify(DamageSource source) {
        if (source.is(DamageTypeTags.IS_FALL)) return Injury.BROKEN_LEGS;
        Entity e = source.getEntity();
        if (e instanceof IronGolem) return Injury.HALVED;
        if (e instanceof WitherSkeleton) return Injury.WITHERED_SIDE; // before the generic skeleton
        if (e instanceof AbstractSkeleton) return Injury.SHOT_LEG;
        if (e instanceof Zombie) return Injury.ZOMBIE_BITE;
        if (e instanceof Creeper || source.is(DamageTypeTags.IS_EXPLOSION)) return Injury.BLOWN_APART;
        if (e instanceof Spider) return Injury.VENOM_LEG;
        if (e instanceof EnderMan) return Injury.HEADLESS;
        if (e instanceof Witch) return Injury.MELTED;
        if (e instanceof Vindicator) return Injury.CHOPPED_ARM;
        if (e instanceof PiglinBrute) return Injury.BOTH_ARMS;
        if (e instanceof Ravager) return Injury.FLATTENED;
        return Injury.KNOCKED_OUT;
    }

    private static void heal(ServerPlayer p) {
        CompoundTag data = p.getPersistentData();
        if (injury(p).crawls) p.setForcedPose(null);
        data.remove(INJURY);
        data.remove(LEFT);
        data.remove(TOTAL);
    }

    private static void sync(ServerPlayer p, boolean fresh, float dx, float dz) {
        CompoundTag data = p.getPersistentData();
        Net.deadpool(p, new Net.Deadpool(p.getId(), hasPowers(p), data.getInt(INJURY),
                data.getInt(LEFT), data.getInt(TOTAL), fresh, dx, dz));
    }

    @SubscribeEvent
    public static void onTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)
                || !p.isAlive() || !hasPowers(p)) return;
        if (p.getHealth() < p.getMaxHealth() && p.tickCount % 15 == 0) p.heal(1);

        // Arrows work their way out one at a time.
        if (p.getArrowCount() > 0 && p.tickCount % 80 == 0) {
            p.setArrowCount(p.getArrowCount() - 1);
            Net.arrowOut(p);
        }

        Injury kind = injury(p);
        if (kind == Injury.NONE) return;
        int left = p.getPersistentData().getInt(LEFT) - 1;
        if (left <= 0) {
            heal(p);
            sync(p, false, 0, 0);
            p.displayClientMessage(Component.translatable("message.thormod.deadpool.healed"), true);
        } else {
            p.getPersistentData().putInt(LEFT, left);
            if (kind.crawls) {
                p.setForcedPose(Pose.SWIMMING);
                p.setSprinting(false);
            }
        }
    }

    // While regrowing, nothing can finish the job.
    @SubscribeEvent
    public static void onAttacked(LivingAttackEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && injury(p) != Injury.NONE
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onTarget(LivingChangeTargetEvent event) {
        if (event.getNewTarget() instanceof ServerPlayer p && injury(p) != Injury.NONE) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onPlayerAttack(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && injury(p).helpless()) event.setCanceled(true);
    }

    // ---- keeping clients up to date ----

    @SubscribeEvent
    public static void onRealDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && injury(p) != Injury.NONE && !event.isCanceled()) {
            heal(p);
            sync(p, false, 0, 0);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) sync(p, false, 0, 0);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) sync(p, false, 0, 0);
    }

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) sync(p, false, 0, 0);
    }

    @SubscribeEvent
    public static void onTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer target && event.getEntity() instanceof ServerPlayer viewer) {
            CompoundTag data = target.getPersistentData();
            Net.deadpoolTo(viewer, new Net.Deadpool(target.getId(), hasPowers(target), data.getInt(INJURY),
                    data.getInt(LEFT), data.getInt(TOTAL), false, 0, 0));
        }
    }
}
