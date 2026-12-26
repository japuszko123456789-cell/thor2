package com.thormod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.thormod.ThorMod;
import com.thormod.deadpool.Injury;
import com.thormod.deadpool.Injury.Parts;
import com.thormod.network.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Missing and regrowing limbs, severed pieces, falling arrows and crawling. */
@Mod.EventBusSubscriber(modid = ThorMod.ID, value = Dist.CLIENT)
public final class DeadpoolClient {
    public static final class State {
        public boolean powers;
        public Injury injury = Injury.NONE;
        private long start;
        private int total = 1;

        public float progress(float partial) {
            return Mth.clamp((ClientState.ticks - start + partial) / total, 0, 1);
        }

        public int secondsLeft() {
            return (int) Math.max(0, (start + total - ClientState.ticks + 19) / 20);
        }

        private float age(float partial) {
            return ClientState.ticks - start + partial;
        }
    }

    /** A piece lying in the world. Purely visual. */
    private static final class Debris {
        int owner;
        int parts;          // model parts to draw, or 0 for an arrow
        Vec3 pos, old, velocity;
        float spin, oldSpin, spinSpeed, facing;
        int age, life, floatTicks;
        boolean grounded;
    }

    private static final Map<Integer, State> STATES = new HashMap<>();
    private static final List<Debris> DEBRIS = new ArrayList<>();
    private static final ItemStack ARROW = new ItemStack(Items.ARROW);
    private static final DustParticleOptions RED = new DustParticleOptions(new Vector3f(0.75F, 0.02F, 0.02F), 1.2F);

    public static State get(int id) {
        return STATES.computeIfAbsent(id, k -> new State());
    }

    private static Injury injuryOf(Player p) {
        State s = STATES.get(p.getId());
        return s == null ? Injury.NONE : s.injury;
    }

    // ---- messages ----

    public static void sync(Net.Deadpool msg) {
        State s = get(msg.entityId());
        Injury before = s.injury;
        s.powers = msg.powers();
        s.injury = Injury.byOrdinal(msg.injury());
        s.total = Math.max(1, msg.total());
        s.start = ClientState.ticks - (msg.total() - msg.left());

        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !(level.getEntity(msg.entityId()) instanceof Player p)) return;
        if (before.crawls && !s.injury.crawls) p.setForcedPose(null);
        if (msg.fresh()) maim(level, p, s.injury, new Vec3(msg.dirX(), 0, msg.dirZ()));
        else if (before != Injury.NONE && s.injury == Injury.NONE) {
            DEBRIS.removeIf(d -> d.owner == msg.entityId() && d.parts != 0);
            burst(level, ParticleTypes.HAPPY_VILLAGER, p.position().add(0, 0.8, 0), 20, 0.5, 0);
            sound(p, SoundEvents.PLAYER_LEVELUP, 0.5F, 1.4F);
        }
    }

    /** The moment of the injury: what flies off, and how. */
    private static void maim(ClientLevel level, Player p, Injury kind, Vec3 toAttacker) {
        RandomSource r = level.random;
        Vec3 away = toAttacker.scale(-1);
        Vec3 side = new Vec3(-toAttacker.z, 0, toAttacker.x);
        Vec3 mid = p.position().add(0, 1.0, 0);
        burst(level, RED, mid, 25, 0.35, 0);
        switch (kind) {
            case BROKEN_LEGS -> {
                sound(p, SoundEvents.BONE_BLOCK_BREAK, 1.6F, 0.7F);
                sound(p, SoundEvents.TURTLE_EGG_CRACK, 1.6F, 0.6F);
                burst(level, ParticleTypes.POOF, p.position(), 16, 0.5, 0.06);
            }
            case HALVED -> { // the golem swings the top half up and leaves the legs behind
                sound(p, SoundEvents.BONE_BLOCK_BREAK, 2.0F, 0.5F);
                sound(p, SoundEvents.IRON_GOLEM_ATTACK, 1.6F, 0.7F);
                piece(p, Parts.LEGS, 0.75, side.scale(0.3).add(0, 0.3, 0), 9, 0);
                burst(level, RED, mid, 50, 0.6, 0);
                p.setDeltaMovement(away.scale(0.5).add(0, 0.6, 0));
            }
            case ZOMBIE_BITE -> { // tugged off toward the biter
                sound(p, SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, 0.8F, 1.4F);
                sound(p, SoundEvents.GENERIC_EAT, 1.6F, 0.7F);
                piece(p, Parts.LEFT_ARM, 1.3, toAttacker.scale(0.3).add(0, 0.2, 0), 22, 0);
            }
            case SHOT_LEG -> {
                sound(p, SoundEvents.ARROW_HIT, 1.6F, 0.7F);
                sound(p, SoundEvents.SKELETON_DEATH, 0.8F, 1.3F);
                piece(p, Parts.RIGHT_LEG, 0.75, away.scale(0.45).add(0, 0.25, 0), 30, 0);
                piece(p, 0, 0.6, away.scale(0.5).add(0, 0.3, 0), 30, 0);
            }
            case VENOM_LEG -> {
                sound(p, SoundEvents.SPIDER_DEATH, 1.0F, 1.2F);
                piece(p, Parts.LEFT_LEG, 0.75, toAttacker.scale(0.2).add(0, 0.2, 0), 14, 0);
                burst(level, ParticleTypes.ITEM_SLIME, p.position().add(0, 0.5, 0), 30, 0.3, 0.05);
            }
            case BLOWN_APART -> {
                sound(p, SoundEvents.GENERIC_EXPLODE, 0.8F, 1.5F);
                for (int part : new int[]{Parts.RIGHT_ARM, Parts.LEFT_ARM, Parts.RIGHT_LEG, Parts.LEFT_LEG}) {
                    piece(p, part, part <= Parts.LEFT_ARM ? 1.3 : 0.7, new Vec3(r.nextGaussian() * 0.25,
                            0.35 + r.nextDouble() * 0.3, r.nextGaussian() * 0.25), 40, 0);
                }
                burst(level, ParticleTypes.LARGE_SMOKE, mid, 20, 0.5, 0.08);
            }
            case HEADLESS -> { // lifted up to enderman height, held, then dropped
                sound(p, SoundEvents.ENDERMAN_SCREAM, 1.2F, 0.9F);
                sound(p, SoundEvents.ENDERMAN_TELEPORT, 1.0F, 0.6F);
                piece(p, Parts.HEAD, 1.55, new Vec3(toAttacker.x * 0.03, 0.05, toAttacker.z * 0.03), 8, 26);
                burst(level, ParticleTypes.PORTAL, mid.add(0, 0.6, 0), 40, 0.4, 0.5);
            }
            case MELTED -> {
                sound(p, SoundEvents.WITCH_CELEBRATE, 1.0F, 1.0F);
                sound(p, SoundEvents.BREWING_STAND_BREW, 1.6F, 0.6F);
                burst(level, ParticleTypes.WITCH, p.position().add(0, 0.4, 0), 60, 0.4, 0.05);
                burst(level, ParticleTypes.BUBBLE_POP, p.position().add(0, 0.2, 0), 30, 0.5, 0.03);
            }
            case CHOPPED_ARM -> {
                sound(p, SoundEvents.AXE_STRIP, 1.6F, 0.6F);
                sound(p, SoundEvents.VINDICATOR_CELEBRATE, 1.0F, 1.0F);
                piece(p, Parts.RIGHT_ARM, 1.35, side.scale(0.35).add(0, 0.35, 0), 55, 0);
            }
            case BOTH_ARMS -> {
                sound(p, SoundEvents.PIGLIN_BRUTE_ANGRY, 1.2F, 0.9F);
                sound(p, SoundEvents.AXE_STRIP, 1.6F, 0.5F);
                piece(p, Parts.RIGHT_ARM, 1.35, side.scale(0.3).add(0, 0.3, 0), 45, 0);
                piece(p, Parts.LEFT_ARM, 1.35, side.scale(-0.3).add(0, 0.3, 0), -45, 0);
            }
            case WITHERED_SIDE -> {
                sound(p, SoundEvents.WITHER_SKELETON_DEATH, 1.4F, 0.6F);
                piece(p, Parts.LEFT_ARM, 1.3, away.scale(0.12).add(0, 0.1, 0), 8, 0);
                piece(p, Parts.LEFT_LEG, 0.7, away.scale(0.1).add(0, 0.05, 0), 8, 0);
                burst(level, ParticleTypes.LARGE_SMOKE, mid, 40, 0.4, 0.02);
            }
            case FLATTENED -> {
                sound(p, SoundEvents.RAVAGER_ROAR, 1.2F, 1.0F);
                sound(p, SoundEvents.SLIME_SQUISH, 2.0F, 0.5F);
                burst(level, ParticleTypes.CLOUD, p.position().add(0, 0.1, 0), 40, 0.7, 0.12);
            }
            default -> {
                sound(p, SoundEvents.PLAYER_ATTACK_CRIT, 1.4F, 0.6F);
                burst(level, ParticleTypes.CRIT, mid, 20, 0.4, 0.3);
            }
        }
    }

    public static void arrowOut(int entityId) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !(level.getEntity(entityId) instanceof Player p)) return;
        RandomSource r = level.random;
        piece(p, 0, 0.6 + r.nextDouble() * 0.8,
                new Vec3(r.nextGaussian() * 0.12, 0.12, r.nextGaussian() * 0.12), 25, 0);
        sound(p, SoundEvents.ITEM_PICKUP, 0.5F, 0.6F);
        burst(level, RED, p.position().add(0, 1, 0), 5, 0.2, 0);
    }

    private static void piece(Player p, int parts, double height, Vec3 velocity, float spin, int floatTicks) {
        if (DEBRIS.size() >= 60) DEBRIS.remove(0);
        Debris d = new Debris();
        d.owner = p.getId();
        d.parts = parts;
        d.pos = d.old = p.position().add(0, height, 0);
        d.velocity = velocity;
        d.spinSpeed = spin;
        d.facing = p.yBodyRot;
        d.floatTicks = floatTicks;
        d.life = parts == 0 ? 60 : STATES.containsKey(p.getId()) ? get(p.getId()).total : 400;
        DEBRIS.add(d);
    }

    private static void sound(Player p, SoundEvent sound, float volume, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        float v = volume * com.thormod.config.ThorConfig.SOUND_VOLUME.get().floatValue();
        if (v > 0) mc.level.playLocalSound(p.getX(), p.getY(), p.getZ(), sound, SoundSource.PLAYERS, v, pitch, false);
    }

    private static void burst(ClientLevel level, ParticleOptions type, Vec3 at, int count, double spread, double speed) {
        RandomSource r = level.random;
        int n = (int) (count * com.thormod.config.ThorConfig.PARTICLE_DENSITY.get());
        for (int i = 0; i < n; i++) {
            level.addParticle(type, at.x + r.nextGaussian() * spread * 0.5, at.y + r.nextGaussian() * spread * 0.5,
                    at.z + r.nextGaussian() * spread * 0.5, r.nextGaussian() * speed,
                    r.nextGaussian() * speed, r.nextGaussian() * speed);
        }
    }

    // ---- ticking ----

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase != TickEvent.Phase.END || mc.level == null || mc.isPaused()) return;

        for (Player p : mc.level.players()) {
            State s = STATES.get(p.getId());
            if (s == null || s.injury == Injury.NONE) continue;
            if (s.injury.crawls) p.setForcedPose(Pose.SWIMMING);
            boolean own = p == mc.player && mc.options.getCameraType().isFirstPerson();
            // Regeneration glow around the stumps.
            if (s.progress(0) > 0.15F && ClientState.ticks % (own ? 10 : 3) == 0) {
                burst(mc.level, ClientState.ticks % 30 == 0 ? ParticleTypes.HEART : RED,
                        p.position().add(0, s.injury.lost(Parts.HEAD) ? 1.5 : 0.5, 0), own ? 1 : 3, 0.5, 0.01);
            }
        }

        Iterator<Debris> it = DEBRIS.iterator();
        while (it.hasNext()) {
            Debris d = it.next();
            d.old = d.pos;
            d.oldSpin = d.spin;
            if (++d.age > d.life) {
                it.remove();
                continue;
            }
            if (d.floatTicks > 0 && d.age < d.floatTicks) { // carried upward before dropping
                d.pos = d.pos.add(d.velocity);
                d.velocity = d.velocity.scale(0.96);
                d.spin += d.spinSpeed;
                continue;
            }
            if (d.grounded) continue;
            Vec3 next = d.pos.add(d.velocity);
            BlockPos below = BlockPos.containing(next.x, next.y - 0.15, next.z);
            if (!mc.level.getBlockState(below).getCollisionShape(mc.level, below).isEmpty()) {
                if (d.velocity.y < -0.25) {
                    d.velocity = new Vec3(d.velocity.x * 0.5, -d.velocity.y * 0.35, d.velocity.z * 0.5);
                } else {
                    d.grounded = true;
                    d.spin = 90; // comes to rest lying flat
                }
            } else {
                d.pos = next;
                d.velocity = d.velocity.scale(0.98).add(0, -0.05, 0);
                d.spin += d.spinSpeed;
            }
            if (d.parts != 0 && d.age < 50 && d.age % 2 == 0) burst(mc.level, RED, d.pos, 2, 0.15, 0);
        }
    }

    // ---- crawling and limping ----

    @SubscribeEvent
    public static void onMovement(MovementInputUpdateEvent event) {
        Injury kind = injuryOf(event.getEntity());
        if (kind == Injury.NONE) return;
        var input = event.getInput();
        input.forwardImpulse *= kind.moveSpeed;
        input.leftImpulse *= kind.moveSpeed;
        if (kind.crawls || kind == Injury.FLATTENED || kind.lost(Parts.LEGS)) input.jumping = false;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        var player = Minecraft.getInstance().player;
        if (player != null && injuryOf(player).helpless()) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    // ---- rendering the body ----

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void renderPre(RenderPlayerEvent.Pre event) {
        event.getPoseStack().pushPose();
        State s = STATES.get(event.getEntity().getId());
        if (s == null || s.injury == Injury.NONE) return;
        float partial = event.getPartialTick();
        float grown = Injury.growth(s.progress(partial));
        PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
        float wobble = 1 + Mth.sin(s.age(partial) * 0.5F) * 0.06F * (1 - grown);

        if (s.injury.lost(Parts.HEAD)) grow(model.head, grown * wobble, grown);
        if (s.injury.lost(Parts.RIGHT_ARM)) grow(model.rightArm, grown * wobble, grown);
        if (s.injury.lost(Parts.LEFT_ARM)) grow(model.leftArm, grown * wobble, grown);
        if (s.injury == Injury.BROKEN_LEGS) { // still attached: crumpled, then straightening
            crumple(model.rightLeg, grown);
            crumple(model.leftLeg, grown);
        } else {
            if (s.injury.lost(Parts.RIGHT_LEG)) grow(model.rightLeg, grown * wobble, grown);
            if (s.injury.lost(Parts.LEFT_LEG)) grow(model.leftLeg, grown * wobble, grown);
        }
        copyLayers(model);

        PoseStack pose = event.getPoseStack();
        if (s.injury == Injury.FLATTENED) {
            float wide = 1.5F - 0.5F * grown;
            pose.scale(wide, 0.12F + 0.88F * grown, wide);
        } else if (s.injury == Injury.MELTED) {
            pose.scale(1 + 0.2F * (1 - grown), 1, 1 + 0.2F * (1 - grown));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void renderPost(RenderPlayerEvent.Post event) {
        // The model is shared by all players, so always put it back.
        PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
        for (ModelPart part : new ModelPart[]{model.head, model.rightArm, model.leftArm, model.rightLeg,
                model.leftLeg}) {
            scale(part, 1, 1);
        }
        copyLayers(model);
        event.getPoseStack().popPose();
    }

    private static void grow(ModelPart part, float length, float grown) {
        scale(part, grown <= 0.001F ? 0 : 0.35F + 0.65F * grown, length);
    }

    private static void crumple(ModelPart leg, float grown) {
        scale(leg, 1.35F - 0.35F * grown, 0.4F + 0.6F * grown);
    }

    private static void scale(ModelPart part, float width, float length) {
        part.xScale = width;
        part.yScale = length;
        part.zScale = width;
    }

    private static void copyLayers(PlayerModel<?> m) {
        m.hat.copyFrom(m.head);
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftSleeve.copyFrom(m.leftArm);
        m.rightPants.copyFrom(m.rightLeg);
        m.leftPants.copyFrom(m.leftLeg);
    }

    @SubscribeEvent
    public static void renderHand(RenderHandEvent event) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        Injury kind = injuryOf(player);
        boolean right = (event.getHand() == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
        if (kind.lost(right ? Parts.RIGHT_ARM : Parts.LEFT_ARM) || kind.helpless()) event.setCanceled(true);
    }

    // ---- severed pieces ----

    @SubscribeEvent
    public static void renderDebris(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || DEBRIS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick();
        Vec3 eye = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        for (Debris d : DEBRIS) {
            Vec3 at = d.old.lerp(d.pos, partial);
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(at.x, at.y + 0.2, at.z));
            float spin = d.grounded ? 90 : Mth.lerp(partial, d.oldSpin, d.spin);
            pose.pushPose();
            pose.translate(at.x - eye.x, at.y - eye.y, at.z - eye.z);
            pose.mulPose(Axis.YP.rotationDegrees(-d.facing));
            pose.mulPose(Axis.XP.rotationDegrees(spin));
            if (d.parts == 0) {
                mc.getItemRenderer().renderStatic(ARROW, ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY,
                        pose, buffers, mc.level, 0);
            } else if (mc.level.getEntity(d.owner) instanceof AbstractClientPlayer owner
                    && mc.getEntityRenderDispatcher().getRenderer(owner) instanceof PlayerRenderer renderer) {
                drawParts(pose, buffers, renderer.getModel(), owner, d.parts, light);
            }
            pose.popPose();
        }
        buffers.endBatch();
    }

    /** Draws limbs with the player's own skin, each centred on the piece's position. */
    private static void drawParts(PoseStack pose, MultiBufferSource buffers, PlayerModel<AbstractClientPlayer> m,
                                  AbstractClientPlayer owner, int parts, int light) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(owner.getSkinTextureLocation()));
        pose.scale(-0.9375F, -0.9375F, 0.9375F); // model space is y-down
        boolean legs = (parts & Parts.LEGS) == Parts.LEGS;
        if ((parts & Parts.HEAD) != 0) {
            draw(pose, out, light, m.head, 0, 4);
            draw(pose, out, light, m.hat, 0, 4);
        }
        if ((parts & Parts.RIGHT_ARM) != 0) {
            draw(pose, out, light, m.rightArm, 1, -4);
            draw(pose, out, light, m.rightSleeve, 1, -4);
        }
        if ((parts & Parts.LEFT_ARM) != 0) {
            draw(pose, out, light, m.leftArm, -1, -4);
            draw(pose, out, light, m.leftSleeve, -1, -4);
        }
        if ((parts & Parts.RIGHT_LEG) != 0) {
            draw(pose, out, light, m.rightLeg, legs ? -2 : 0, -6);
            draw(pose, out, light, m.rightPants, legs ? -2 : 0, -6);
        }
        if ((parts & Parts.LEFT_LEG) != 0) {
            draw(pose, out, light, m.leftLeg, legs ? 2 : 0, -6);
            draw(pose, out, light, m.leftPants, legs ? 2 : 0, -6);
        }
    }

    private static void draw(PoseStack pose, VertexConsumer out, int light, ModelPart part, float x, float y) {
        PartPose saved = part.storePose();
        float sx = part.xScale, sy = part.yScale, sz = part.zScale;
        boolean visible = part.visible;
        part.loadPose(PartPose.offset(x, y, 0));
        scale(part, 1, 1);
        part.visible = true;
        part.render(pose, out, light, OverlayTexture.NO_OVERLAY);
        part.loadPose(saved);
        part.xScale = sx;
        part.yScale = sy;
        part.zScale = sz;
        part.visible = visible;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        STATES.clear();
        DEBRIS.clear();
    }
}
