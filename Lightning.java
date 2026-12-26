package com.thormod.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Branching bolts drawn as camera-facing additive ribbons: wide glow, inner blue, white core. */
public final class Lightning {

    public static void bolt(VertexConsumer out, Matrix4f m, Vec3 eye, Vec3 from, Vec3 to, long seed,
                            float width, int color, float alpha, int detail, boolean branches) {
        if (alpha <= 0.01F) return;
        Random r = new Random(seed);
        List<Vec3> points = jagged(from, to, r, detail);
        draw(out, m, eye, points, width, color, alpha);
        if (!branches) return;
        double length = from.distanceTo(to);
        for (int i = 2; i < points.size() - 2; i += 3) {
            if (r.nextFloat() > 0.55F) continue;
            Vec3 start = points.get(i);
            Vec3 end = start.add(to.subtract(from).normalize().scale(length * 0.15))
                    .add(random(r).scale(length * 0.25));
            draw(out, m, eye, jagged(start, end, r, Math.max(1, detail - 2)), width * 0.5F, color, alpha * 0.7F);
        }
    }

    private static Vec3 random(Random r) {
        return new Vec3(r.nextDouble() - 0.5, r.nextDouble() - 0.5, r.nextDouble() - 0.5);
    }

    /** Midpoint displacement. */
    private static List<Vec3> jagged(Vec3 a, Vec3 b, Random r, int detail) {
        List<Vec3> points = new ArrayList<>();
        points.add(a);
        points.add(b);
        double spread = a.distanceTo(b) * 0.28;
        for (int level = 0; level < detail; level++) {
            List<Vec3> next = new ArrayList<>(points.size() * 2);
            for (int i = 0; i < points.size() - 1; i++) {
                next.add(points.get(i));
                next.add(points.get(i).add(points.get(i + 1)).scale(0.5).add(random(r).scale(spread)));
            }
            next.add(points.get(points.size() - 1));
            points = next;
            spread *= 0.52;
        }
        return points;
    }

    private static void draw(VertexConsumer out, Matrix4f m, Vec3 eye, List<Vec3> points,
                             float width, int color, float alpha) {
        int r = color >> 16 & 255, g = color >> 8 & 255, b = color & 255;
        for (int i = 0; i < points.size() - 1; i++) {
            Vec3 a = points.get(i), c = points.get(i + 1);
            ribbon(out, m, eye, a, c, width * 3.5F, r, g, b, (int) (alpha * 45));
            ribbon(out, m, eye, a, c, width * 1.6F, r, g, b, (int) (alpha * 120));
            ribbon(out, m, eye, a, c, width * 0.55F, 235, 250, 255, (int) (alpha * 255));
        }
    }

    public static void ribbon(VertexConsumer out, Matrix4f m, Vec3 eye, Vec3 a, Vec3 b, float width,
                              int r, int g, int bl, int alpha) {
        Vec3 side = b.subtract(a).cross(eye.subtract(a));
        if (side.lengthSqr() < 1.0E-10) return;
        side = side.normalize().scale(width);
        quad(out, m, a.add(side), a.subtract(side), b.subtract(side), b.add(side), r, g, bl, alpha, alpha);
    }

    /** Flat expanding ring on the ground, fading toward its inner edge. */
    public static void ring(VertexConsumer out, Matrix4f m, Vec3 c, float radius, float thickness,
                            int color, float alpha) {
        int r = color >> 16 & 255, g = color >> 8 & 255, b = color & 255;
        float inner = Math.max(0, radius - thickness);
        for (int i = 0; i < 48; i++) {
            float a0 = Mth.TWO_PI * i / 48, a1 = Mth.TWO_PI * (i + 1) / 48;
            quad(out, m, c.add(Mth.cos(a0) * radius, 0, Mth.sin(a0) * radius),
                    c.add(Mth.cos(a1) * radius, 0, Mth.sin(a1) * radius),
                    c.add(Mth.cos(a1) * inner, 0, Mth.sin(a1) * inner),
                    c.add(Mth.cos(a0) * inner, 0, Mth.sin(a0) * inner),
                    r, g, b, (int) (alpha * 190), 0);
        }
    }

    /** Emits both windings so back-face culling never hides it. */
    private static void quad(VertexConsumer out, Matrix4f m, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                             int r, int g, int bl, int alphaAB, int alphaCD) {
        vertex(out, m, a, r, g, bl, alphaAB);
        vertex(out, m, b, r, g, bl, alphaAB);
        vertex(out, m, c, r, g, bl, alphaCD);
        vertex(out, m, d, r, g, bl, alphaCD);
        vertex(out, m, d, r, g, bl, alphaCD);
        vertex(out, m, c, r, g, bl, alphaCD);
        vertex(out, m, b, r, g, bl, alphaAB);
        vertex(out, m, a, r, g, bl, alphaAB);
    }

    private static void vertex(VertexConsumer out, Matrix4f m, Vec3 p, int r, int g, int b, int a) {
        out.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(r, g, b, a).endVertex();
    }
}
