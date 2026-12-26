package com.thormod.registry;

import com.thormod.ThorMod;
import com.thormod.entity.ThrownWeaponEntity;
import com.thormod.item.ThorWeaponItem;
import com.thormod.item.WeaponType;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModRegistry {
    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, ThorMod.ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ThorMod.ID);
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, ThorMod.ID);
    private static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, ThorMod.ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ThorMod.ID);

    public static final RegistryObject<Item> MJOLNIR =
            ITEMS.register("mjolnir", () -> new ThorWeaponItem(WeaponType.MJOLNIR));
    public static final RegistryObject<Item> SERUM =
            ITEMS.register("deadpool_serum", com.thormod.deadpool.SerumItem::new);

    public static final RegistryObject<EntityType<ThrownWeaponEntity>> THROWN_WEAPON =
            ENTITIES.register("thrown_weapon", () -> EntityType.Builder
                    .<ThrownWeaponEntity>of(ThrownWeaponEntity::new, MobCategory.MISC)
                    .sized(0.8F, 0.8F).clientTrackingRange(10).updateInterval(1)
                    .noSave().fireImmune().build("thrown_weapon"));

    public static final RegistryObject<SimpleParticleType> SPARK =
            PARTICLES.register("spark", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> GLOW =
            PARTICLES.register("glow", () -> new SimpleParticleType(true));

    public static final RegistryObject<SoundEvent> HUM = sound("hum");
    public static final RegistryObject<SoundEvent> CRACKLE = sound("crackle");
    public static final RegistryObject<SoundEvent> SWING = sound("swing");
    public static final RegistryObject<SoundEvent> THROW = sound("throw");
    public static final RegistryObject<SoundEvent> RETURNING = sound("returning");
    public static final RegistryObject<SoundEvent> CATCH = sound("catch");
    public static final RegistryObject<SoundEvent> HAMMER_IMPACT = sound("hammer_impact");
    public static final RegistryObject<SoundEvent> LAUNCH = sound("launch");
    public static final RegistryObject<SoundEvent> WIND = sound("wind");
    public static final RegistryObject<SoundEvent> STRIKE = sound("strike");
    public static final RegistryObject<SoundEvent> SLAM = sound("slam");
    public static final RegistryObject<SoundEvent> THUNDER = sound("thunder");

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("thor", () ->
            CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.thormod"))
                    .icon(() -> new ItemStack(MJOLNIR.get()))
                    .displayItems((params, out) -> {
                        out.accept(MJOLNIR.get());
                        out.accept(SERUM.get());
                    }).build());

    private static RegistryObject<SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ThorMod.id(name)));
    }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        ENTITIES.register(bus);
        SOUNDS.register(bus);
        PARTICLES.register(bus);
        TABS.register(bus);
    }
}
