package com.thormod.client;

import com.thormod.ThorMod;
import com.thormod.combat.Phase;
import com.thormod.deadpool.Injury;
import com.thormod.item.ThorWeaponItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Ability bar for Mjolnir: three diamond ability slots down the side of the screen opposite the
 * main hand. Also the regeneration bar for the healing factor.
 */
@Mod.EventBusSubscriber(modid = ThorMod.ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ThorHud {
    private static final ResourceLocation SLAM = ThorMod.id("textures/gui/slam.png");
    private static final ResourceLocation THROW = ThorMod.id("textures/gui/throw.png");
    private static final ResourceLocation FLIGHT = ThorMod.id("textures/gui/flight.png");
    private static final int RADIUS = 17, SPACING = 46;
    private static final float[] readyFlash = new float[3];
    private static final boolean[] wasReady = {true, true, true};
    private static float shown, lastTime;

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("thor_hud", ThorHud::render);
        event.registerAboveAll("regen_hud", ThorHud::renderRegen);
    }

    private static boolean hidden(Minecraft mc) {
        return mc.player == null || mc.options.hideGui || mc.options.renderDebug || mc.player.isSpectator();
    }

    private static void render(ForgeGui gui, GuiGraphics g, float partial, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (hidden(mc)) return;
        boolean holding = mc.player.getMainHandItem().getItem() instanceof ThorWeaponItem;
        float now = ClientState.ticks + partial;
        float dt = Mth.clamp(now - lastTime, 0, 5);
        lastTime = now;
        shown += ((holding ? 1 : 0) - shown) * (1 - (float) Math.exp(-dt * 0.4F));
        for (int i = 0; i < 3; i++) readyFlash[i] = Math.max(0, readyFlash[i] - dt / 12);
        if (shown < 0.02F) return;

        boolean left = mc.player.getMainArm() == HumanoidArm.RIGHT; // always opposite the hammer
        int slide = (int) ((1 - shown) * 70);
        int cx = left ? 27 - slide : width - 27 + slide;
        int top = height / 2 - SPACING;
        ClientState.Anim a = ClientState.get(mc.player.getId());
        Font font = mc.font;
        boolean away = holding && ThorWeaponItem.isThrown(mc.player.getMainHandItem());

        // energy rail joining the slots, with a spark running down it
        g.fill(cx - 1, top, cx + 1, top + SPACING * 2, 0x804A90E0);
        int spark = top + (int) ((now * 3) % (SPACING * 2));
        g.fill(cx - 2, spark, cx + 2, spark + 5, 0xFFDDF2FF);

        // header
        text(g, font, "MJOLNIR", cx, top - RADIUS - 13, left, 0xFFEAF6FF);

        slot(g, font, 0, cx, top, left, SLAM, "Thunder Slam",
                key(mc.options.keyAttack.getTranslatedKeyMessage().getString()),
                "charge", partial, now, a.phase == Phase.CHARGE);
        slot(g, font, 1, cx, top + SPACING, left, THROW, "Hammer Throw",
                key(mc.options.keyUse.getTranslatedKeyMessage().getString()),
                "throw", partial, now, away);
        slot(g, font, 2, cx, top + SPACING * 2, left, FLIGHT, "Flight",
                "2x " + key(mc.options.keyJump.getTranslatedKeyMessage().getString()),
                "flight", partial, now, a.phase.airborne());

        // flight energy under the last slot
        if (a.phase.airborne()) {
            float energy = a.phase == Phase.HOVER
                    ? 1 - a.age(partial) / a.weapon.stats().flightDuration.get() : a.phase == Phase.LAUNCH ? 1 : 0;
            int x = left ? cx - RADIUS : cx + RADIUS - 70;
            int y = top + SPACING * 2 + RADIUS + 6;
            g.fill(x - 1, y - 1, x + 71, y + 5, 0xC0050B16);
            g.fillGradient(x, y, x + (int) (70 * Mth.clamp(energy, 0, 1)), y + 4, 0xFFCDEBFF, 0xFF2D7BFF);
        }
    }

    private static void slot(GuiGraphics g, Font font, int index, int cx, int cy, boolean left,
                             ResourceLocation icon, String name, String key, String ability,
                             float partial, float now, boolean active) {
        float cooling = ClientState.cooldownFraction(ability, partial);
        boolean ready = cooling <= 0;
        if (ready && !wasReady[index]) readyFlash[index] = 1;
        wasReady[index] = ready;
        float pulse = 0.5F + 0.5F * Mth.sin(now * 0.3F);

        int glow = active ? 0x60FFFFFF : readyFlash[index] > 0 ? (int) (readyFlash[index] * 160) << 24 | 0x9FD8FF
                : ready ? 0x282F8CFF : 0;
        if (glow != 0) diamond(g, cx, cy, RADIUS + 4 + (active ? (int) (pulse * 2) : 0), glow, glow);
        int rim = active ? 0xFFFFFFFF : ready ? 0xFF5FB4FF : 0xFF3A465C;
        diamond(g, cx, cy, RADIUS, rim, rim);
        diamond(g, cx, cy, RADIUS - 2, 0xF0122648, 0xF0050B18);

        float shade = ready || active ? 1 : 0.35F;
        g.setColor(shade, shade, shade, 1);
        g.blit(icon, cx - 8, cy - 8, 0, 0, 16, 16, 16, 16);
        g.setColor(1, 1, 1, 1);

        if (!ready && !active) { // cooldown shade drains downward, seconds on top
            int rows = (int) (cooling * (RADIUS * 2 - 4));
            int inner = RADIUS - 2;
            for (int dy = inner - rows; dy <= inner; dy++) {
                int half = inner - Math.abs(dy);
                g.fill(cx - half, cy + dy, cx + half, cy + dy + 1, 0x70FF8A2A);
            }
            String seconds = String.valueOf((int) Math.ceil(ClientState.cooldownSeconds(ability, partial)));
            g.drawString(font, seconds, cx - font.width(seconds) / 2, cy - 4, 0xFFFFFFFF, true);
        }

        text(g, font, name, cx + (left ? RADIUS + 6 : -RADIUS - 6), cy - 9, left,
                ready || active ? 0xFFE8F4FF : 0xFF8793AA);
        // key cap
        int w = font.width(key) + 6;
        int x = left ? cx + RADIUS + 6 : cx - RADIUS - 6 - w;
        g.fill(x, cy + 1, x + w, cy + 12, 0xB0081428);
        g.fill(x, cy + 11, x + w, cy + 12, rim);
        g.drawString(font, key, x + 3, cy + 3, 0xFF9CCBFF, false);
    }

    /** Draws from x toward the screen centre. */
    private static void text(GuiGraphics g, Font font, String s, int x, int y, boolean left, int color) {
        int start = left ? (s.equals("MJOLNIR") ? x - RADIUS : x) : x - (s.equals("MJOLNIR")
                ? font.width(s) - RADIUS : font.width(s));
        g.drawString(font, s, start, y, color, true);
    }

    private static void diamond(GuiGraphics g, int cx, int cy, int r, int top, int bottom) {
        for (int dy = -r; dy <= r; dy++) {
            int half = r - Math.abs(dy);
            g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, dy < 0 ? top : bottom);
        }
    }

    private static String key(String name) {
        return name.replace("Left Button", "LMB").replace("Right Button", "RMB");
    }

    private static void renderRegen(ForgeGui gui, GuiGraphics g, float partial, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (hidden(mc)) return;
        DeadpoolClient.State s = DeadpoolClient.get(mc.player.getId());
        if (s.injury == Injury.NONE) return;
        if (s.injury == Injury.HEADLESS) { // you cannot see much without a head
            int alpha = (int) (220 * (1 - Injury.growth(s.progress(partial))));
            g.fill(0, 0, width, height, alpha << 24);
        }
        float progress = s.progress(partial);
        int x = width / 2 - 70, y = height - 68;
        Component label = Component.translatable("hud.thormod.regrowing",
                Component.translatable("hud.thormod.part." + s.injury.key), s.secondsLeft());
        g.drawString(mc.font, label, width / 2 - mc.font.width(label) / 2, y - 11, 0xFFFF7070, true);
        g.fill(x - 1, y - 1, x + 141, y + 6, 0xD0100406);
        g.fillGradient(x, y, x + (int) (140 * progress), y + 5, 0xFFFF6A5A, 0xFF9A0F18);
    }
}
