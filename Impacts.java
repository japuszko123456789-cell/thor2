package com.thormod.combat;

import com.thormod.ThorMod;
import com.thormod.config.ThorConfig;
import com.thormod.item.WeaponType;
import com.thormod.network.EffectType;
import com.thormod.network.Net;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeHooks;

import java.util.ArrayList;
import java.util.List;

public final class Impacts {
    private static final ResourceKey<DamageType> THUNDER =
            ResourceKey.create(Registries.DAMAGE_TYPE, ThorMod.id("thunder"));

    public static boolean canHit(ServerPlayer owner, Entity e) {
        if (e == owner || !(e instanceof LivingEntity living) || !living.isAlive()) return false;
        if (e instanceof ArmorStand || e.isSpectator() || e.isAlliedTo(owner)) return false;
        if (e instanceof TamableAnimal pet && pet.isOwnedBy(owner)) return false;
        if (e instanceof Player other && (other.isCreative() || !owner.canHarmPlayer(other))) return false;
        return true;
    }

    /** Damages one entity once. Returns true if the hit landed. */
    public static boolean hit(ServerPlayer owner, Entity direct, LivingEntity target,
                              double damage, Vec3 from, double knockback) {
        DamageSource source = new DamageSource(owner.level().registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(THUNDER), direct, owner);
        if (!target.hurt(source, (float) damage)) return false;
        Vec3 away = new Vec3(target.getX() - from.x, 0, target.getZ() - from.z);
        away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0, owner.getYRot()) : away.normalize();
        double k = knockback * Math.max(0, 1 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        target.setDeltaMovement(away.x * k, 0.25 + k * 0.3, away.z * k);
        target.hurtMarked = true;
        return true;
    }

    public static void area(ServerPlayer owner, WeaponType weapon, Vec3 center, double radius,
                            double damage, double knockback, EffectType effect) {
        ServerLevel level = owner.serverLevel();
        AABB box = new AABB(center, center).inflate(radius, radius * 0.6, radius);
        List<Integer> struck = new ArrayList<>();
        for (Entity e : level.getEntities(owner, box, x -> canHit(owner, x))) {
            double distance = e.position().distanceTo(center);
            if (distance > radius) continue;
            double falloff = 1.0 - 0.5 * (distance / radius); // full at the centre, half at the rim
            if (hit(owner, owner, (LivingEntity) e, damage * falloff, center, knockback * (0.5 + falloff))
                    && struck.size() < 24) {
                struck.add(e.getId());
            }
        }
        if (ThorConfig.BLOCK_DAMAGE.get()) breakBlocks(owner, center, radius * 0.4);
        Net.effect(owner, effect, weapon, center, (float) radius,
                struck.stream().mapToInt(Integer::intValue).toArray());
    }

    private static void breakBlocks(ServerPlayer owner, Vec3 center, double radius) {
        if (!owner.mayBuild()) return;
        ServerLevel level = owner.serverLevel();
        BlockPos origin = BlockPos.containing(center);
        int r = (int) Math.ceil(radius);
        int broken = 0;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -1, -r), origin.offset(r, 1, r))) {
            if (broken >= 60) return;
            if (!pos.closerThan(origin, radius) || !level.mayInteract(owner, pos)) continue;
            BlockState state = level.getBlockState(pos);
            float hardness = state.getDestroySpeed(level, pos);
            if (state.isAir() || state.hasBlockEntity() || hardness < 0 || hardness > 1.5F) continue;
            // Fires the Forge break event so claim and protection mods can veto.
            if (ForgeHooks.onBlockBreakEvent(level, owner.gameMode.getGameModeForPlayer(), owner, pos.immutable()) == -1) {
                continue;
            }
            level.destroyBlock(pos, true, owner);
            broken++;
        }
    }
}
