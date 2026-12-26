package com.thormod.entity;

import com.thormod.combat.AbilityManager;
import com.thormod.combat.Impacts;
import com.thormod.item.ThorWeaponItem;
import com.thormod.item.WeaponType;
import com.thormod.network.EffectType;
import com.thormod.network.Net;
import com.thormod.registry.ModRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * The flying weapon. It holds only a display copy of the stack: the real one stays in the owner's
 * inventory, so losing this entity can never lose or duplicate the item.
 */
public class ThrownWeaponEntity extends Entity {
    private static final EntityDataAccessor<ItemStack> STACK =
            SynchedEntityData.defineId(ThrownWeaponEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Integer> WEAPON =
            SynchedEntityData.defineId(ThrownWeaponEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> RETURNING =
            SynchedEntityData.defineId(ThrownWeaponEntity.class, EntityDataSerializers.BOOLEAN);

    private UUID ownerId;
    private double travelled;
    private int returnTicks;
    private boolean exploded;
    private final Set<Integer> alreadyHit = new HashSet<>();
    /** Client only: recent positions for the lightning trail. */
    public final Deque<Vec3> trail = new ArrayDeque<>();

    public ThrownWeaponEntity(EntityType<? extends ThrownWeaponEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public static ThrownWeaponEntity create(ServerPlayer owner, ItemStack stack, WeaponType weapon) {
        ThrownWeaponEntity e = new ThrownWeaponEntity(ModRegistry.THROWN_WEAPON.get(), owner.level());
        Vec3 look = owner.getLookAngle();
        Vec3 start = owner.getEyePosition().add(look.scale(0.3)).subtract(0, 0.5, 0);
        e.setPos(start.x, start.y, start.z);
        e.setDeltaMovement(look.scale(weapon.stats().throwSpeed.get()));
        e.ownerId = owner.getUUID();
        ItemStack display = stack.copy();
        display.removeTagKey(ThorWeaponItem.THROWN_TAG);
        e.entityData.set(STACK, display);
        e.entityData.set(WEAPON, weapon.ordinal());
        return e;
    }

    public ItemStack displayStack() {
        return entityData.get(STACK);
    }

    public WeaponType weapon() {
        return WeaponType.byOrdinal(entityData.get(WEAPON));
    }

    public boolean returning() {
        return entityData.get(RETURNING);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            trail.addFirst(position());
            while (trail.size() > 9) trail.removeLast();
            return;
        }
        Player found = ownerId == null ? null : level().getPlayerByUUID(ownerId);
        if (!(found instanceof ServerPlayer owner) || !owner.isAlive() || owner.isSpectator()
                || !AbilityManager.isProjectileLive(owner, getUUID()) || findStack(owner) == null) {
            discard();
            return;
        }
        if (returning()) tickReturn(owner);
        else tickOutbound(owner);
    }

    private void tickOutbound(ServerPlayer owner) {
        Vec3 from = position();
        Vec3 to = from.add(getDeltaMovement());
        BlockHitResult block = level().clip(new ClipContext(from, to,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (block.getType() != HitResult.Type.MISS) to = block.getLocation();

        strikeAlong(owner, from, to, weapon().stats().throwDamage.get());
        travelled += from.distanceTo(to);
        setPos(to.x, to.y, to.z);

        if (block.getType() != HitResult.Type.MISS) {
            explode(owner, to);
            startReturn(owner);
        } else if (travelled >= weapon().stats().throwDistance.get()) {
            startReturn(owner);
        }
    }

    private void tickReturn(ServerPlayer owner) {
        returnTicks++;
        Vec3 target = owner.position().add(0, owner.getBbHeight() * 0.65, 0);
        Vec3 delta = target.subtract(position());
        double speed = Math.min(weapon().stats().throwSpeed.get() * 1.3, 0.5 + returnTicks * 0.14);
        if (delta.length() <= speed + 0.6 || returnTicks > 160) {
            ItemStack stack = findStack(owner);
            if (stack != null) stack.removeTagKey(ThorWeaponItem.THROWN_TAG);
            AbilityManager.projectileDone(owner, getUUID());
            Net.effect(owner, EffectType.CATCH, weapon(), target, 0);
            discard();
            return;
        }
        Vec3 step = delta.normalize().scale(speed);
        setDeltaMovement(step);
        Vec3 to = position().add(step);
        strikeAlong(owner, position(), to, weapon().stats().throwDamage.get() * 0.6);
        setPos(to.x, to.y, to.z);
    }

    private void startReturn(ServerPlayer owner) {
        entityData.set(RETURNING, true);
        Net.effect(owner, EffectType.RETURN, weapon(), position(), 0);
    }

    /** Sweeps the path so fast throws cannot tunnel. Each entity is hit once per throw. */
    private void strikeAlong(ServerPlayer owner, Vec3 from, Vec3 to, double damage) {
        double pad = 0.5 * weapon().power;
        AABB sweep = new AABB(from, to).inflate(pad + 0.5);
        for (Entity e : level().getEntities(this, sweep, x -> Impacts.canHit(owner, x))) {
            AABB bounds = e.getBoundingBox().inflate(pad);
            if (alreadyHit.contains(e.getId()) || !(bounds.contains(from) || bounds.clip(from, to).isPresent())) {
                continue;
            }
            alreadyHit.add(e.getId());
            Impacts.hit(owner, this, (LivingEntity) e, damage, from, weapon().stats().knockback.get());
            Vec3 at = e.position().add(0, e.getBbHeight() * 0.5, 0);
            Net.effect(owner, EffectType.HIT, weapon(), at, 1.5F, e.getId());
        }
    }

    /** Small area blast when the throw strikes a block. Once per throw. */
    private void explode(ServerPlayer owner, Vec3 at) {
        if (exploded) return;
        exploded = true;
        WeaponType w = weapon();
        double radius = 2.5;
        Impacts.area(owner, w, at, radius, w.stats().throwDamage.get() * 0.5,
                w.stats().knockback.get(), EffectType.THROW_IMPACT);
    }

    private ItemStack findStack(ServerPlayer owner) {
        for (int i = 0; i < owner.getInventory().getContainerSize(); i++) {
            ItemStack s = owner.getInventory().getItem(i);
            if (isMine(s)) return s;
        }
        ItemStack carried = owner.containerMenu.getCarried();
        return isMine(carried) ? carried : null;
    }

    private boolean isMine(ItemStack s) {
        return ThorWeaponItem.isThrown(s) && s.getTag().getUUID(ThorWeaponItem.THROWN_TAG).equals(getUUID());
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(STACK, ItemStack.EMPTY);
        entityData.define(WEAPON, 0);
        entityData.define(RETURNING, false);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
