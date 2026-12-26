package com.thormod.client;

import com.thormod.combat.Phase;
import com.thormod.item.ThorWeaponItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.Map;

/**
 * Every animation is a target pose computed from the current state. Each frame the shown pose eases
 * toward the target, so all transitions are blended and nothing can stay stuck.
 */
public final class Animator {
    public static final int INSPECT_TICKS = 100;

    // third person: main arm xyz, off arm xyz, main leg, off leg, head pitch
    private static final int MX = 0, MY = 1, MZ = 2, OX = 3, OY = 4, OZ = 5, ML = 6, OL = 7, HEAD = 8, PARTS = 9;

    public record Body(float lean, float drop) {
    }

    private static final class Smooth {
        final float[] value = new float[PARTS];
        final float[] weight = new float[PARTS];
        final float[] hand = new float[6]; // first person: x, y, z, yaw, pitch, roll
        float lean, drop;
        float poseTime, bodyTime, handTime;
    }

    private static final class Target {
        final float[] value = new float[PARTS];
        final float[] weight = new float[PARTS];

        void set(int part, float v) {
            value[part] = v;
            weight[part] = 1;
        }

        void main(float x, float y, float z) {
            set(MX, x);
            set(MY, y);
            set(MZ, z);
        }

        void off(float x, float y, float z) {
            set(OX, x);
            set(OY, y);
            set(OZ, z);
        }

        void legs(float main, float off) {
            set(ML, main);
            set(OL, off);
        }
    }

    private static final Map<Integer, Smooth> STATES = new HashMap<>();

    private static Smooth state(int id) {
        return STATES.computeIfAbsent(id, k -> new Smooth());
    }

    public static void clear() {
        STATES.clear();
    }

    /** True once the hammer is out in front and pulling the player. */
    public static boolean gripping(int id) {
        ClientState.Anim a = ClientState.get(id);
        return a.phase == Phase.HOVER || a.phase == Phase.DIVE
                || (a.phase == Phase.LAUNCH && a.age(0) >= Phase.WHIRL_TICKS);
    }

    private static float ease(float t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Fraction to move toward the target for the time passed since the last frame. */
    private static float step(float now, float last) {
        float dt = now - last;
        return dt < 0 || dt > 20 ? 1 : 1 - (float) Math.exp(-dt * 0.55F);
    }

    // ---- third person arms, legs and head ----

    public static void pose(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        boolean right = arm == HumanoidArm.RIGHT;
        float s = right ? 1 : -1;
        float partial = Minecraft.getInstance().getFrameTime();
        float now = ClientState.ticks + partial;
        ClientState.Anim a = ClientState.get(entity.getId());
        float age = a.age(partial);
        Target t = new Target();
        boolean whirling = false;

        switch (a.phase) {
            case CHARGE -> {
                if (age < 7) {
                    t.main(-3.2F, 0, 0.3F * s);
                    t.off(-1.5F, 0.2F * s, -0.2F * s);
                    t.legs(-0.9F, 0.7F);
                } else {
                    t.main(-0.45F, -0.25F * s, 0);
                    t.off(0.9F, 0, -0.6F * s);
                    t.legs(-1.1F, 0.5F);
                }
            }
            case LAUNCH -> {
                if (age < Phase.WHIRL_TICKS) {
                    whirling = true;
                    t.main(-age * age * 0.22F, 0, 0.35F * s);
                    t.off(-0.3F, 0, -0.9F * s);
                    t.legs(-0.5F, 0.45F);
                } else {
                    t.main(-Mth.PI, 0, 0.05F * s);
                    t.off(0.15F, 0, -0.15F * s);
                    t.legs(0.05F, 0.35F);
                    t.set(HEAD, -0.6F);
                }
            }
            case HOVER -> {
                float wave = Mth.sin(age * 0.45F) * 0.07F;
                t.main(-Mth.PI, 0, 0.04F * s);
                if (age < Phase.CRUISE_DELAY) {
                    t.off(-0.2F, 0, -0.7F * s);
                    t.legs(-0.35F, 0.2F);
                } else {
                    t.off(0.12F + wave, 0, -0.14F * s);
                    t.legs(0.08F + wave, 0.22F - wave);
                    t.set(HEAD, -1.25F);
                }
            }
            case DIVE -> {
                t.main(-Mth.PI, 0, 0);
                t.off(0.7F, 0, -0.45F * s);
                t.legs(0.15F, 0.55F);
                t.set(HEAD, -0.95F);
            }
            case LANDING -> {
                if (age < 17) { // hero landing: hammer to the ground, free arm swept back
                    t.main(-0.75F, -0.15F * s, 0.12F * s);
                    t.off(0.95F, 0, -0.75F * s);
                    t.legs(-1.45F, 0.75F);
                    t.set(HEAD, age < 11 ? 0.55F : -0.1F);
                } else { // rise and raise the hammer to the sky
                    t.main(-3.0F, 0, 0.2F * s);
                    t.off(0.1F, 0, -0.35F * s);
                    t.legs(0, 0);
                    t.set(HEAD, -0.5F);
                }
            }
            default -> idlePose(t, entity, a, s, partial);
        }

        Smooth m = state(entity.getId());
        float k = step(now, m.poseTime);
        m.poseTime = now;
        for (int i = 0; i < PARTS; i++) {
            if (t.weight[i] > 0) {
                float from = m.weight[i] < 0.02F ? t.value[i] : m.value[i];
                m.value[i] = whirling && i == MX ? t.value[i] : from + (t.value[i] - from) * k;
            }
            m.weight[i] += (t.weight[i] - m.weight[i]) * k;
        }
        // After the whirl, keep an equivalent angle so the arm does not unwind.
        if (!whirling && m.value[MX] < -Mth.PI * 1.5F) {
            m.value[MX] = (float) Math.IEEEremainder(m.value[MX], Mth.TWO_PI);
            if (m.value[MX] > 1.6F) m.value[MX] -= Mth.TWO_PI;
        }

        ModelPart main = right ? model.rightArm : model.leftArm;
        ModelPart off = right ? model.leftArm : model.rightArm;
        ModelPart mainLeg = right ? model.rightLeg : model.leftLeg;
        ModelPart offLeg = right ? model.leftLeg : model.rightLeg;
        main.xRot = Mth.lerp(m.weight[MX], main.xRot, m.value[MX]);
        main.yRot = Mth.lerp(m.weight[MY], main.yRot, m.value[MY]);
        main.zRot = Mth.lerp(m.weight[MZ], main.zRot, m.value[MZ]);
        off.xRot = Mth.lerp(m.weight[OX], off.xRot, m.value[OX]);
        off.yRot = Mth.lerp(m.weight[OY], off.yRot, m.value[OY]);
        off.zRot = Mth.lerp(m.weight[OZ], off.zRot, m.value[OZ]);
        mainLeg.xRot = Mth.lerp(m.weight[ML], mainLeg.xRot, m.value[ML]);
        offLeg.xRot = Mth.lerp(m.weight[OL], offLeg.xRot, m.value[OL]);
        model.head.xRot = Mth.lerp(m.weight[HEAD], model.head.xRot, m.value[HEAD]);
        if (a.phase != Phase.NONE) model.crouching = false; // sneak is the dive key in flight
    }

    /** Throwing, waiting, catching, inspecting and the ready stance. */
    private static void idlePose(Target t, LivingEntity entity, ClientState.Anim a, float s, float partial) {
        float thrown = ClientState.ticks - a.thrownAt + partial;
        float caught = ClientState.ticks - a.caughtAt + partial;
        if (thrown < 4) {
            t.main(-2.9F, -0.3F * s, 0.25F * s);
            t.off(-1.4F, 0.3F * s, 0);
            t.legs(0.5F, -0.6F);
        } else if (thrown < 12) {
            t.main(-0.7F, -0.6F * s, 0);
            t.off(0.6F, 0, -0.4F * s);
            t.legs(-0.6F, 0.5F);
        } else if (ThorWeaponItem.isThrown(entity.getMainHandItem())) {
            t.main(-1.55F, -0.1F * s, 0); // open hand waiting for the return
            t.off(0.2F, 0, -0.25F * s);
        } else if (caught < 6) {
            t.main(-1.1F, -0.3F * s, 0.35F * s); // the catch drives the arm back
            t.off(-0.7F, 0, -0.7F * s);
            t.legs(-0.35F, 0.45F);
        } else if (a.inspectAt >= 0) {
            float u = (ClientState.ticks - a.inspectAt + partial) / INSPECT_TICKS;
            float lift = Mth.sin(ease(u * 1.4F - 0.2F) * Mth.PI);
            t.main(-1.35F - 0.35F * lift, -0.55F * s + Mth.sin(u * Mth.TWO_PI) * 0.3F * s, 0.1F * s);
            t.off(-0.85F, 0.6F * s, -0.1F * s);
            t.set(HEAD, 0.45F - 0.2F * lift);
        } else {
            t.set(MX, -0.3F);
            t.weight[MX] = 0.6F;
            t.set(MZ, 0.1F * s);
        }
    }

    // ---- third person whole body ----

    public static Body body(LivingEntity entity, float partial) {
        ClientState.Anim a = ClientState.get(entity.getId());
        float age = a.age(partial);
        float lean = 0, drop = 0;
        switch (a.phase) {
            case CHARGE -> lean = age < 7 ? 15 : 45;
            case LAUNCH -> {
                lean = age < Phase.WHIRL_TICKS ? 18 : 0;
                drop = age < Phase.WHIRL_TICKS ? 0.18F : 0;
            }
            case HOVER -> lean = age < Phase.CRUISE_DELAY ? -6 : Mth.clamp(90 + entity.getViewXRot(partial), 15, 165);
            case DIVE -> lean = 145;
            case LANDING -> {
                lean = age < 17 ? 32 : -6;
                drop = age < 17 ? 0.45F : 0;
            }
            default -> { }
        }
        Smooth m = state(entity.getId());
        float now = ClientState.ticks + partial;
        float k = step(now, m.bodyTime);
        m.bodyTime = now;
        // The landing snaps in fast, everything else flows.
        float kk = a.phase == Phase.LANDING && age < 4 ? Math.min(1, k * 2.5F) : k * 0.7F;
        m.lean += (lean - m.lean) * kk;
        m.drop += (drop - m.drop) * kk;
        return new Body(m.lean, m.drop);
    }

    // ---- first person ----

    /** Returns {x, y, z, yaw, pitch, roll} offsets for the hand. */
    public static float[] hand(LivingEntity player, int s, float partial) {
        ClientState.Anim a = ClientState.get(player.getId());
        float age = a.age(partial);
        float now = ClientState.ticks + partial;
        float thrown = ClientState.ticks - a.thrownAt + partial;
        float caught = ClientState.ticks - a.caughtAt + partial;
        float[] t = new float[6];
        boolean raw = false;

        switch (a.phase) {
            case CHARGE -> {
                if (age < 7) set(t, -s * 0.15F, 0.35F, 0, 0, 55, s * 12);
                else set(t, -s * 0.25F, -0.25F, -0.2F, 0, -90, -s * 10);
            }
            case LAUNCH -> {
                if (age < Phase.WHIRL_TICKS) { // whirl the hammer by its strap
                    raw = true;
                    set(t, -s * 0.25F + Mth.cos(age * 1.6F) * 0.16F, 0.15F + Mth.sin(age * 1.6F) * 0.16F,
                            -0.1F, 0, 15, -s * age * age * 11);
                } else {
                    set(t, -s * 0.35F, 0.45F, 0, 0, -25, 0);
                }
            }
            case HOVER -> {
                if (age < Phase.CRUISE_DELAY) {
                    set(t, -s * 0.2F, 0.22F, 0, s * 10, -10, s * 8);
                } else {
                    set(t, -s * 0.46F + Mth.sin(age * 1.3F) * 0.006F, 0.2F + Mth.cos(age * 1.7F) * 0.006F,
                            -0.2F, 0, -76, 0);
                }
            }
            case DIVE -> set(t, -s * 0.46F, 0.08F, -0.25F, 0, -108, 0);
            case LANDING -> {
                if (age < 17) set(t, -s * 0.2F, -0.3F, -0.1F, 0, -95, -s * 12);
                else set(t, -s * 0.3F, 0.4F, 0, s * 15, 12, 0);
            }
            default -> {
                if (thrown < 4) {
                    set(t, 0, 0.15F, 0.2F, 0, 50, s * 15);
                } else if (thrown < 9) {
                    set(t, -s * 0.2F, 0, -0.5F, 0, -80, 0);
                } else if (caught < 6) {
                    set(t, 0, 0.08F, 0.25F, 0, 40, s * 22);
                } else if (a.inspectAt >= 0) {
                    inspect(t, (ClientState.ticks - a.inspectAt + partial) / INSPECT_TICKS, s);
                }
            }
        }

        Smooth m = state(player.getId());
        float k = step(now, m.handTime);
        m.handTime = now;
        for (int i = 0; i < 6; i++) {
            if (i < 3) m.hand[i] += (t[i] - m.hand[i]) * k;
            else m.hand[i] += Mth.wrapDegrees(t[i] - m.hand[i]) * (raw && i == 5 ? 1 : k);
        }
        return m.hand;
    }

    private static void set(float[] t, float x, float y, float z, float yaw, float pitch, float roll) {
        t[0] = x;
        t[1] = y;
        t[2] = z;
        t[3] = yaw;
        t[4] = pitch;
        t[5] = roll;
    }

    /** Lift to the centre, turn it over to admire both faces, give it a flip, settle back. */
    private static void inspect(float[] t, float u, int s) {
        if (u < 0.6F) {
            float turn = ease((u - 0.18F) / 0.3F);
            set(t, -s * 0.34F, 0.2F, 0.05F, s * (35 - 110 * turn), 12, s * (20 - 30 * turn));
        } else if (u < 0.82F) {
            float flip = ease((u - 0.6F) / 0.22F);
            set(t, -s * 0.34F, 0.2F + Mth.sin(flip * Mth.PI) * 0.2F, 0.05F, -s * 75 * (1 - flip),
                    12 - 360 * flip, -s * 10 * (1 - flip));
        }
    }
}
