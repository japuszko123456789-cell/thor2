package com.thormod.item;

import com.thormod.client.WeaponClientExtensions;
import com.thormod.combat.AbilityManager;
import com.thormod.config.ThorConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;

public class ThorWeaponItem extends Item {
    /** NBT key holding the projectile's UUID. The stack never leaves the inventory while thrown. */
    public static final String THROWN_TAG = "ThorThrown";

    private final WeaponType type;

    public ThorWeaponItem(WeaponType type) {
        super(new Item.Properties().durability(2000).rarity(Rarity.EPIC).fireResistant());
        this.type = type;
    }

    public WeaponType type() {
        return type;
    }

    public static boolean isThrown(ItemStack stack) {
        return stack.hasTag() && stack.getTag().hasUUID(THROWN_TAG);
    }

    @Override
    public int getMaxDamage(ItemStack stack) {
        return ThorConfig.SERVER_SPEC.isLoaded() ? type.stats().durability.get() : 2000;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity holder, int slot, boolean selected) {
        // Self-repair: if the projectile is gone for any reason, the weapon is back.
        if (!level.isClientSide && holder instanceof ServerPlayer player && isThrown(stack)
                && !AbilityManager.isProjectileLive(player, stack.getTag().getUUID(THROWN_TAG))) {
            stack.removeTagKey(THROWN_TAG);
        }
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || oldStack.getItem() != newStack.getItem();
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        for (int i = 1; i <= 4; i++) {
            tip.add(Component.translatable("tooltip.thormod." + type.id + "." + i)
                    .withStyle(i == 4 ? ChatFormatting.DARK_GRAY : ChatFormatting.AQUA));
        }
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new WeaponClientExtensions(type));
    }
}
