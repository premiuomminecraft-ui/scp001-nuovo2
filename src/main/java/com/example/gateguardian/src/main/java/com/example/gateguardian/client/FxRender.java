package com.example.gateguardian.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/** Piccolo aiuto per disegnare geometria luminosa senza texture. */
public final class FxRender {
    private FxRender() { }

    private static void vertex(VertexConsumer vc, Matrix4f m, float[] p, int rgb, int alpha) {
        vc.vertex(m, p[0], p[1], p[2])
                .color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, Mth.clamp(alpha, 0, 255))
                .endVertex();
    }

    /** Quad a doppia faccia: a,b usano alpha0; c,d usano alpha1. */
    public static void quad(VertexConsumer vc, PoseStack pose, float[] a, float[] b,
                            float[] c, float[] d, int rgb, int alpha0, int alpha1) {
        Matrix4f m = pose.last().pose();
        vertex(vc, m, a, rgb, alpha0);
        vertex(vc, m, b, rgb, alpha0);
        vertex(vc, m, c, rgb, alpha1);
        vertex(vc, m, d, rgb, alpha1);

        vertex(vc, m, d, rgb, alpha1);
        vertex(vc, m, c, rgb, alpha1);
        vertex(vc, m, b, rgb, alpha0);
        vertex(vc, m, a, rgb, alpha0);
    }

    /** Cilindro, cono o disco (se y0 == y1) lungo l'asse Y. */
    public static void tube(VertexConsumer vc, PoseStack pose, float r0, float r1,
                            float y0, float y1, int sides, int rgb, int alpha0, int alpha1) {
        for (int i = 0; i < sides; i++) {
            float a = Mth.TWO_PI * i / sides;
            float b = Mth.TWO_PI * (i + 1) / sides;
            quad(vc, pose,
                    new float[]{Mth.cos(a) * r0, y0, Mth.sin(a) * r0},
                    new float[]{Mth.cos(b) * r0, y0, Mth.sin(b) * r0},
                    new float[]{Mth.cos(b) * r1, y1, Mth.sin(b) * r1},
                    new float[]{Mth.cos(a) * r1, y1, Mth.sin(a) * r1},
                    rgb, alpha0, alpha1);
        }
    }
}
