package com.thormod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.thormod.item.WeaponType;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/** Connects the item to the animator. */
public class WeaponClientExtensions implements IClientItemExtensions {
    private static final HumanoidModel.ArmPose MJOLNIR_POSE = HumanoidModel.ArmPose.create(
            "THORMOD_MJOLNIR", false, Animator::pose);

    public WeaponClientExtensions(WeaponType type) {
    }

    @Override
    public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
        return hand == InteractionHand.MAIN_HAND ? MJOLNIR_POSE : null;
    }

    @Override
    public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack,
                                           float partial, float equip, float swing) {
        if (arm != player.getMainArm()) return false;
        int s = arm == HumanoidArm.RIGHT ? 1 : -1;
        float[] h = Animator.hand(player, s, partial);
        pose.translate(s * 0.56F + h[0], -0.52F - equip * 0.6F + h[1], -0.72F + h[2]);
        pose.mulPose(Axis.YP.rotationDegrees(h[3]));
        pose.mulPose(Axis.XP.rotationDegrees(h[4]));
        pose.mulPose(Axis.ZP.rotationDegrees(h[5]));
        return true;
    }
}
