package com.thormod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.thormod.ThorMod;
import com.thormod.combat.Phase;
import com.thormod.config.ThorConfig;
import com.thormod.entity.ThrownWeaponEntity;
import com.thormod.item.ThorWeaponItem;
import com.thormod.item.WeaponType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Short-lived effects and all world-space lightning. */
@Mod.EventBusSubscriber(modid = ThorMod.ID, value = Dist.CLIENT)
public final class LightningEffects {
    private interface Drawer {
        void draw(VertexConsumer out, Matrix4f m, Vec3 eye, float age, float fade, long flicker, float partial);
    }

    private record Effect(long start, int life, Drawer drawer) {
    }

    private static final List<Effect> ACTIVE = new ArrayList<>();
    private static final int MAX_EFFECTS = 160;

    private static float intensity() {
        return ThorConfig.LIGHTNING_INTENSITY.get().floatValue();
    }

    private static void add(int life, Drawer drawer) {
        if (intensity() > 0 && ACTIVE.size() < MAX_EFFECTS) {
            ACTIVE.add(new Effect(ClientState.ticks, life, drawer));
        }
    }

    public static void clear() {
        ACTIVE.clear();
    }

    public static void skyStrike(Vec3 at, float height, WeaponType w) {
        long seed = at.hashCode() * 31L + ClientState.ticks;
        add(10, (out, m, eye, age, fade, flicker, pt) -> Lightning.bolt(out, m, eye,
                at.add(0, height, 0), at, seed + flicker, 0.09F * w.power, w.color, fade, 6, true));
    }

    public static void shockwave(Vec3 at, float radius, int life, WeaponType w) {
        add(life, (out, m, eye, age, fade, flicker, pt) -> {
            float grow = 1 - (float) Math.pow(1 - Math.min(1, age / life), 3);
            Lightning.ring(out, m, at.add(0, 0.08, 0), radius * grow, radius * 0.22F, w.color, fade);
        });
    }

    public static void flash(Vec3 at, float size, WeaponType w) {
        add(6, (out, m, eye, age, fade, flicker, pt) -> {
            Random r = new Random(flicker * 7919);
            for (int i = 0; i < 6; i++) {
                Vec3 end = at.add(new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).scale(size * 0.6));
                Lightning.bolt(out, m, eye, at, end, r.nextLong(), 0.035F * w.power, w.color, fade, 3, false);
            }
        });
    }

    /** Electricity crawling over entities that were struck. */
    public static void wrap(int[] ids, int life, WeaponType w) {
        if (ids.length == 0) return;
        add(life, (out, m, eye, age, fade, flicker, pt) -> {
            ClientLevel level = Minecraft.getInstance().level;
            for (int id : ids) {
                Entity e = level.getEntity(id);
                if (e == null) continue;
                Random r = new Random(flicker * 31 + id);
                Vec3 base = e.getPosition(pt);
                for (int i = 0; i < 3; i++) {
                    Lightning.bolt(out, m, eye, around(base, e, r), around(base, e, r), r.nextLong(),
                            0.018F, w.color, fade, 3, false);
                }
            }
        });
    }

    private static Vec3 around(Vec3 base, Entity e, Random r) {
        float a = r.nextFloat() * Mth.TWO_PI;
        double radius = e.getBbWidth() * 0.65;
        return base.add(Mth.cos(a) * radius, r.nextFloat() * e.getBbHeight(), Mth.sin(a) * radius);
    }

    /** The big ground impact: rings, spreading ground bolts, sky strikes and a lingering field. */
    public static void impact(Vec3 at, float radius, WeaponType w, boolean god) {
        long seed = at.hashCode() + ClientState.ticks * 131L;
        int spokes = (int) ((god ? 14 : 8) * w.power);
        flash(at.add(0, 0.6, 0), radius * 0.45F, w);
        shockwave(at, radius, 14, w);
        if (god) {
            shockwave(at, radius * 1.25F, 22, w);
            shockwave(at, radius * 0.65F, 30, w);
        }
        add(god ? 22 : 14, (out, m, eye, age, fade, flicker, pt) -> {
            Random r = new Random(seed);
            float grow = Math.min(1, age / 5F);
            for (int i = 0; i < spokes; i++) {
                float a = Mth.TWO_PI * (i + r.nextFloat() * 0.6F) / spokes;
                Vec3 end = at.add(Mth.cos(a) * radius * grow, 0.15, Mth.sin(a) * radius * grow);
                Lightning.bolt(out, m, eye, at.add(0, 0.15, 0), end, seed + i + flicker * 97,
                        0.055F * w.power, w.color, fade, 5, true);
            }
        });
        int strikes = (int) ((god ? 7 : 3) * w.power);
        Random r = new Random(seed * 17);
        for (int i = 0; i < strikes; i++) {
            float a = Mth.TWO_PI * i / strikes + r.nextFloat();
            float d = radius * (0.35F + r.nextFloat() * 0.55F);
            skyStrike(at.add(Mth.cos(a) * d, 0, Mth.sin(a) * d), (god ? 28 : 12) * w.power, w);
        }
        if (god) {
            skyStrike(at, 40 * w.power, w);
            add((int) (45 * w.power), (out, m, eye, age, fade, flicker, pt) -> {
                Random f = new Random(seed + flicker * 13);
                for (int i = 0; i < 10; i++) {
                    float a = f.nextFloat() * Mth.TWO_PI;
                    float d = f.nextFloat() * radius * 0.7F;
                    Vec3 low = at.add(Mth.cos(a) * d, 0.05, Mth.sin(a) * d);
                    Lightning.bolt(out, m, eye, low, low.add(f.nextGaussian() * 0.6, 0.4 + f.nextFloat() * 1.4,
                            f.nextGaussian() * 0.6), f.nextLong(), 0.022F, w.color, fade, 3, false);
                }
            });
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || intensity() <= 0) return;
        float pt = event.getPartialTick();
        Vec3 eye = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-eye.x, -eye.y, -eye.z);
        Matrix4f m = pose.last().pose();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer out = buffers.getBuffer(RenderType.lightning());
        long flicker = ClientState.ticks / 2;

        ACTIVE.removeIf(e -> ClientState.ticks - e.start() >= e.life());
        for (Effect e : ACTIVE) {
            float age = ClientState.ticks - e.start() + pt;
            float fade = Math.max(0, 1 - age / e.life()) * Math.min(1, intensity());
            e.drawer().draw(out, m, eye, age, fade, flicker, pt);
        }
        for (Player p : mc.level.players()) {
            if (p.distanceToSqr(eye) < 64 * 64 && !p.isSpectator() && !p.isInvisible()) {
                aura(mc, out, m, eye, p, pt, flicker);
            }
        }
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof ThrownWeaponEntity thrown) trail(mc, out, m, eye, thrown, pt, flicker);
        }
        buffers.endBatch(RenderType.lightning());
        pose.popPose();
    }

    /** Arcs around a held weapon, plus the body aura and chaining bolts during abilities. */
    private static void aura(Minecraft mc, VertexConsumer out, Matrix4f m, Vec3 eye, Player p,
                             float pt, long flicker) {
        if (!(p.getMainHandItem().getItem() instanceof ThorWeaponItem item)
                || ThorWeaponItem.isThrown(p.getMainHandItem())) return;
        WeaponType w = item.type();
        ClientState.Anim anim = ClientState.get(p.getId());
        Phase phase = anim.phase;
        Vec3 base = p.getPosition(pt);
        float yaw = Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot) * Mth.DEG_TO_RAD;
        double side = p.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
        Vec3 front = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        boolean raised = phase.airborne() || phase == Phase.CHARGE;
        Vec3 head = base.add(right.scale(0.42 * side)).add(front.scale(raised ? 0.1 : 0.4))
                .add(0, raised ? 2.25 : 0.75, 0);
        boolean cruising = phase == Phase.HOVER && anim.age(pt) > Phase.CRUISE_DELAY;
        if (cruising) head = base.add(0, 0.9, 0).add(p.getViewVector(pt).scale(1.6));
        boolean own = p == mc.player && mc.options.getCameraType().isFirstPerson();
        boolean storm = mc.level.isThundering();
        Random r = new Random(flicker * 341 + p.getId());

        // First-person weapon arcs are drawn in hand space instead (see renderHand).
        if (!own && (storm || r.nextFloat() < 0.55F)) {
            int arcs = (int) (w.power * (storm || raised ? 4 : 2));
            for (int i = 0; i < arcs; i++) {
                Lightning.bolt(out, m, eye, head.add(jitter(r, 0.25 * w.power)), head.add(jitter(r, 0.4 * w.power)),
                        r.nextLong(), 0.008F * w.power, w.color, 0.85F, 3, false);
            }
        }
        if (cruising) { // crackling wake behind the flyer
            Vec3 back = p.getViewVector(pt).scale(-1);
            for (int i = 0; i < 3; i++) {
                Vec3 start = base.add(0, 0.9, 0).add(jitter(r, 0.7));
                Lightning.bolt(out, m, eye, start, start.add(back.scale(2.5 + r.nextDouble() * 2)).add(jitter(r, 0.8)),
                        r.nextLong(), 0.022F, w.color, 0.75F, 4, false);
            }
        }
        if (phase.airborne() && !(own && cruising)) {
            float charge = phase == Phase.DIVE ? 1.6F : 0.6F + Math.min(1, anim.age(pt) / 80F);
            for (int i = 0; i < (int) (4 * charge * w.power); i++) {
                Vec3 end = around(base, p, r);
                // In first person, keep body arcs below eye level so the view stays readable.
                if (own) end = new Vec3(end.x, Math.min(end.y, base.y + 0.9), end.z);
                Vec3 start = own ? base.add(jitter(r, 0.8)) : head;
                Lightning.bolt(out, m, eye, start, end, r.nextLong(), 0.015F * w.power, w.color, 0.8F, 4, false);
            }
        }
        if (phase == Phase.CHARGE || phase == Phase.DIVE) {
            int linked = 0;
            for (LivingEntity target : mc.level.getEntitiesOfClass(LivingEntity.class,
                    p.getBoundingBox().inflate(6 * w.power), t -> t != p && t.isAlive())) {
                Lightning.bolt(out, m, eye, head, target.getPosition(pt).add(0, target.getBbHeight() * 0.6, 0),
                        flicker * 53 + target.getId(), 0.02F * w.power, w.color, 0.75F, 5, false);
                if (++linked >= 3) break;
            }
        }
    }

    private static Vec3 jitter(Random r, double s) {
        return new Vec3((r.nextDouble() - 0.5) * s, (r.nextDouble() - 0.5) * s, (r.nextDouble() - 0.5) * s);
    }

    private static void trail(Minecraft mc, VertexConsumer out, Matrix4f m, Vec3 eye, ThrownWeaponEntity e,
                              float pt, long flicker) {
        WeaponType w = e.weapon();
        float heavy = w.power * (e.returning() ? 1.25F : 1);
        Vec3 previous = e.getPosition(pt).add(0, 0.4, 0);
        int i = 0;
        for (Vec3 point : e.trail) {
            Vec3 next = point.add(0, 0.4, 0);
            float fade = 1 - i / 10F;
            Lightning.bolt(out, m, eye, previous, next, flicker * 71 + i, 0.05F * heavy * fade, w.color, fade, 3, false);
            previous = next;
            i++;
        }
        Vec3 center = e.getPosition(pt).add(0, 0.4, 0);
        Random r = new Random(flicker * 997 + e.getId());
        for (int k = 0; k < (int) (4 * heavy); k++) {
            Lightning.bolt(out, m, eye, center, center.add(jitter(r, 1.6 * heavy)), r.nextLong(),
                    0.015F * heavy, w.color, 0.9F, 3, false);
        }
    }

    @SubscribeEvent
    public static void renderHand(RenderHandEvent event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || intensity() <= 0
                || !(event.getItemStack().getItem() instanceof ThorWeaponItem item)
                || ThorWeaponItem.isThrown(event.getItemStack())) return;
        Minecraft mc = Minecraft.getInstance();
        WeaponType w = item.type();
        long flicker = ClientState.ticks / 2;
        Random r = new Random(flicker * 1291);
        boolean strong = mc.level.isThundering() || ClientState.localPhase() != Phase.NONE;
        if (!strong && r.nextFloat() > 0.5F) return;
        double side = mc.player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        Vec3 head = ClientState.localPhase().airborne() ? new Vec3(side * 0.12, -0.1, -1.0)
                : new Vec3(side * 0.5, -0.18 - event.getEquipProgress() * 0.6, -0.8);
        VertexConsumer out = event.getMultiBufferSource().getBuffer(RenderType.lightning());
        Matrix4f m = event.getPoseStack().last().pose();
        for (int i = 0; i < (int) (w.power * (strong ? 4 : 2)); i++) {
            Lightning.bolt(out, m, Vec3.ZERO, head.add(jitter(r, 0.22 * w.power)), head.add(jitter(r, 0.3 * w.power)),
                    r.nextLong(), 0.0022F * w.power, w.color, 0.8F * Math.min(1, intensity()), 3, false);
        }
    }
}
