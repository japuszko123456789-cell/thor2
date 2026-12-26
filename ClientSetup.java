package com.thormod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.thormod.ThorMod;
import com.thormod.entity.ThrownWeaponEntity;
import com.thormod.item.ThorWeaponItem;
import com.thormod.registry.ModRegistry;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = ThorMod.ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientSetup {

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            var item = ModRegistry.MJOLNIR.get();
            ItemProperties.register(item, ThorMod.id("thrown"), (stack, level, holder, seed) ->
                    holder != null && ThorWeaponItem.isThrown(stack) ? 1.0F : 0.0F);
            ItemProperties.register(item, ThorMod.id("flying"), (stack, level, holder, seed) ->
                    holder != null && holder.getMainHandItem() == stack && Animator.gripping(holder.getId()) ? 1.0F : 0.0F);
        });
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModRegistry.THROWN_WEAPON.get(), ThrownRenderer::new);
    }

    @SubscribeEvent
    public static void particles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModRegistry.SPARK.get(), sprites -> new EnergyParticle.Provider(sprites, false));
        event.registerSpriteSet(ModRegistry.GLOW.get(), sprites -> new EnergyParticle.Provider(sprites, true));
    }

    private static class ThrownRenderer extends EntityRenderer<ThrownWeaponEntity> {
        private final net.minecraft.client.renderer.entity.ItemRenderer items;

        ThrownRenderer(EntityRendererProvider.Context context) {
            super(context);
            items = context.getItemRenderer();
        }

        @Override
        public void render(ThrownWeaponEntity e, float yaw, float partial, PoseStack pose,
                           MultiBufferSource buffers, int light) {
            pose.pushPose();
            pose.translate(0, 0.4, 0);
            var v = e.getDeltaMovement();
            var motion = e.position().subtract(e.xOld, e.yOld, e.zOld);
            if (motion.lengthSqr() > 1.0E-4) v = motion;
            pose.mulPose(Axis.YP.rotationDegrees((float) Math.toDegrees(Math.atan2(v.x, v.z))));
            float spin = (e.tickCount + partial) * 42;
            pose.mulPose(Axis.XP.rotationDegrees(spin));
            pose.mulPose(Axis.YP.rotationDegrees(90));
            pose.scale(1.2F, 1.2F, 1.2F);
            items.renderStatic(e.displayStack(), ItemDisplayContext.NONE, 0xF000F0, OverlayTexture.NO_OVERLAY,
                    pose, buffers, e.level(), e.getId());
            pose.popPose();
            super.render(e, yaw, partial, pose, buffers, light);
        }

        @Override
        public ResourceLocation getTextureLocation(ThrownWeaponEntity e) {
            return TextureAtlas.LOCATION_BLOCKS;
        }
    }
}
