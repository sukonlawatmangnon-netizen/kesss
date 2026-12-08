package com.kesshura.client;

import com.kesshura.config.KConfig;
import com.kesshura.entity.KesshuraEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;

import java.util.Locale;

/**
 * หลอดเลือดกำหนดเอง (แทน boss bar ของ vanilla ที่ถูกซ่อนไว้)
 *  - กรอบลายญี่ปุ่นทอง-ดำ (ลายคามอน/ข้าวหลามตัด + ขอบทอง)
 *  - เลือดแดงไหลเคลื่อนไหว, ghost damage (แถบจางตามหลัง)
 *  - แถบ Blood Veil ทอง/ขาวแยกต่างหาก
 *  - ขีด phase ที่ 75/50/25/10% พร้อมตัวเลข phase I-V
 *  - ชื่อบอส + ตัวเลขเลือดย่อหน่วย (350K / 500K)
 *  - สั่นตอน Blood Rebirth, เปลี่ยนสีตอน Enrage
 * และ vignette แดง (phase 5 / Crimson Domain / Roar / แฟลช)
 */
public final class BossHud {
    private BossHud() {}

    private static final String[] ROMAN = {"I", "II", "III", "IV", "V"};
    private static final float[] MARKS = {0.75f, 0.50f, 0.25f, 0.10f};

    private static float shown = 1f;
    private static float ghost = 1f;
    private static float shownVeil = 1f;
    private static int ghostDelay;
    private static long lastTick = -1;
    private static float lastFrac = 1f;

    private static final int GOLD = 0xFFD9A63A;
    private static final int GOLD_DARK = 0xFF7A5A18;
    private static final int GOLD_LIGHT = 0xFFFFE9A8;
    private static final int BLACK = 0xFF0B0A10;

    public static String fmt(double v) {
        if (v >= 1.0E9) return String.format(Locale.ROOT, "%.2fB", v / 1.0E9);
        if (v >= 1.0E6) return String.format(Locale.ROOT, "%.2fM", v / 1.0E6);
        if (v >= 1.0E4) return String.format(Locale.ROOT, "%.0fK", v / 1.0E3);
        if (v >= 1.0E3) return String.format(Locale.ROOT, "%.1fK", v / 1.0E3);
        return String.format(Locale.ROOT, "%.0f", v);
    }

    private static void diamond(GuiGraphics g, int cx, int cy, int radius, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            int w = radius - Math.abs(dy);
            g.fill(cx - w, cy + dy, cx + w + 1, cy + dy + 1, color);
        }
    }

    private static int argb(int alpha, int rgb) {
        return (Mth.clamp(alpha, 0, 255) << 24) | (rgb & 0xFFFFFF);
    }

    // ================================================================
    //  หลอดเลือด
    // ================================================================
    public static void renderBar(ForgeGui gui, GuiGraphics g, float pt, int sw, int sh) {
        KesshuraEntity b = ClientBoss.current;
        Minecraft mc = Minecraft.getInstance();
        if (b == null || mc.level == null || !KConfig.CLIENT.bossBar.get() || mc.options.hideGui) return;
        Font font = mc.font;

        float max = Math.max(1f, b.syncedMax());
        float frac = Mth.clamp(b.syncedHp() / max, 0f, 1f);
        float veilMax = b.syncedVeilMax();
        float veilFrac = veilMax > 0 ? Mth.clamp(b.syncedVeil() / veilMax, 0f, 1f) : 0f;
        boolean enraged = b.isEnraged();
        boolean rebirth = b.hasFlag(KesshuraEntity.FLAG_REBIRTH);
        int phase = Mth.clamp(b.syncedPhase(), 1, 5);
        long gt = mc.level.getGameTime();
        float time = gt + pt;

        // อัปเดตแถบ ghost ทีละ tick ของเกม
        if (gt != lastTick) {
            lastTick = gt;
            if (frac < lastFrac - 0.0001f) ghostDelay = 22;
            lastFrac = frac;
            if (ghostDelay > 0) {
                ghostDelay--;
            } else {
                ghost += (frac - ghost) * 0.07f;
            }
            if (frac > ghost) ghost = frac;
        }
        shown += (frac - shown) * 0.2f;
        shownVeil += (veilFrac - shownVeil) * 0.25f;

        // สั่นตอน Blood Rebirth
        int shakeX = 0, shakeY = 0;
        if (rebirth) {
            shakeX = (int) (Math.sin(time * 2.3f) * 3 + Math.cos(time * 5.1f));
            shakeY = (int) (Math.cos(time * 2.9f) * 2);
        }

        int barW = Math.min(440, sw - 120);
        int barH = 14;
        int x0 = (sw - barW) / 2 + shakeX;
        int y0 = 30 + shakeY;

        int frameGold = enraged ? 0xFFFF7A2A : GOLD;
        int frameDark = enraged ? 0xFF6A1808 : GOLD_DARK;
        int topRed = enraged ? 0xFFFFA23A : 0xFFF03A4C;
        int botRed = enraged ? 0xFFC03000 : 0xFF7A0818;
        int bgRed = enraged ? 0xFF2A0C02 : 0xFF2A0508;

        // ---------- ชื่อบอส ----------
        String name = "Kesshura: Sovereign of Blood" + (enraged ? "  \u2014  ENRAGED" : "");
        int nameColor = enraged ? 0xFFFF8A3A : GOLD_LIGHT;
        g.drawCenteredString(font, name, sw / 2 + shakeX, y0 - 17 + shakeY / 2, nameColor);

        // ---------- กรอบทอง-ดำ ----------
        g.fill(x0 - 7, y0 - 6, x0 + barW + 7, y0 + barH + 6, frameDark);
        g.fill(x0 - 6, y0 - 5, x0 + barW + 6, y0 + barH + 5, frameGold);
        g.fill(x0 - 4, y0 - 3, x0 + barW + 4, y0 + barH + 3, BLACK);
        g.fill(x0 - 3, y0 - 2, x0 + barW + 3, y0 + barH + 2, frameDark);
        g.fill(x0 - 2, y0 - 1, x0 + barW + 2, y0 + barH + 1, BLACK);
        // ลายฟันปลา/ข้าวหลามตัดเล็กตามขอบบน-ล่าง
        for (int x = x0 - 2; x < x0 + barW + 2; x += 10) {
            diamond(g, x + 5, y0 - 4, 1, frameGold);
            diamond(g, x + 5, y0 + barH + 4, 1, frameGold);
        }
        // คามอนซ้าย-ขวา
        int cy = y0 + barH / 2;
        for (int side = 0; side < 2; side++) {
            int cx = side == 0 ? x0 - 20 : x0 + barW + 20;
            diamond(g, cx, cy, 13, frameDark);
            diamond(g, cx, cy, 12, frameGold);
            diamond(g, cx, cy, 10, BLACK);
            diamond(g, cx, cy, 9, frameDark);
            diamond(g, cx, cy, 8, BLACK);
        }
        // เลข phase (ซ้าย)
        String rom = ROMAN[phase - 1];
        g.drawString(font, rom, x0 - 20 - font.width(rom) / 2, cy - 4, enraged ? 0xFFFF8A3A : GOLD_LIGHT, true);
        // เครื่องหมายขวา: จุดแดงเต้นเป็นจังหวะ
        int pulse = (int) (140 + 115 * Math.sin(time * 0.25f));
        diamond(g, x0 + barW + 20, cy, 4, argb(255, 0) | (pulse << 16) | 0x101020);
        // มุมทอง
        g.fill(x0 - 9, y0 - 8, x0 - 3, y0 - 5, frameGold);
        g.fill(x0 + barW + 3, y0 - 8, x0 + barW + 9, y0 - 5, frameGold);
        g.fill(x0 - 9, y0 + barH + 5, x0 - 3, y0 + barH + 8, frameGold);
        g.fill(x0 + barW + 3, y0 + barH + 5, x0 + barW + 9, y0 + barH + 8, frameGold);

        // ---------- เลือด ----------
        g.fill(x0, y0, x0 + barW, y0 + barH, bgRed);
        int ghostW = (int) (barW * ghost);
        int redW = (int) (barW * shown);
        if (ghostW > redW) {
            g.fill(x0 + redW, y0, x0 + ghostW, y0 + barH, 0xCCF2E4DE); // ghost damage
        }
        if (redW > 0) {
            g.fillGradient(x0, y0, x0 + redW, y0 + barH, topRed, botRed);
            // เลือดไหล: แถบแสงเคลื่อนที่ไปตามความยาว
            for (int x = 0; x < redW; x += 3) {
                float wave = 0.5f + 0.5f * Mth.sin(x * 0.085f - time * 0.28f + Mth.sin(x * 0.03f + time * 0.07f) * 2f);
                int a = (int) (wave * 70);
                g.fill(x0 + x, y0 + 2, Math.min(x0 + x + 3, x0 + redW), y0 + barH - 2, argb(a, 0xFFB0B0));
            }
            g.fill(x0, y0, x0 + redW, y0 + 2, 0x66FFFFFF);
            g.fill(x0, y0 + barH - 2, x0 + redW, y0 + barH, 0x55000000);
            // หยดเลือดไหลลงด้านล่างที่ปลายแถบ
            int dripX = x0 + redW - 1;
            int dripLen = 2 + (int) (2 + 2 * Mth.sin(time * 0.3f));
            g.fill(dripX - 1, y0 + barH, dripX + 1, y0 + barH + dripLen, botRed);
        }
        // ขีด phase 75/50/25/10%
        for (int i = 0; i < MARKS.length; i++) {
            int mx = x0 + (int) (barW * MARKS[i]);
            g.fill(mx - 1, y0 - 3, mx + 1, y0 + barH + 3, frameGold);
            g.fill(mx, y0 - 3, mx + 1, y0 + barH + 3, GOLD_LIGHT);
            String r2 = ROMAN[i + 1];
            g.pose().pushPose();
            g.pose().translate(mx - font.width(r2) * 0.3f, y0 + barH + 5, 0);
            g.pose().scale(0.6f, 0.6f, 1f);
            g.drawString(font, r2, 0, 0, phase >= i + 2 ? 0xFF8A7A5A : GOLD_LIGHT, false);
            g.pose().popPose();
        }

        // ---------- Blood Veil ----------
        int vy = y0 + barH + 8;
        if (veilMax > 0) {
            int vh = 5;
            g.fill(x0 + barW / 8, vy - 1, x0 + barW - barW / 8, vy + vh + 1, BLACK);
            g.fill(x0 + barW / 8 + 1, vy, x0 + barW - barW / 8 - 1, vy + vh, 0xFF2A2210);
            int vw = (int) ((barW - barW / 4 - 2) * shownVeil);
            int vx = x0 + barW / 8 + 1;
            if (vw > 0) {
                g.fillGradient(vx, vy, vx + vw, vy + vh, 0xFFFFF6CC, 0xFFD39A1C);
                float shimmer = ((time * 2.2f) % (vw + 40)) - 20;
                int s0 = Mth.clamp(vx + (int) shimmer, vx, vx + vw);
                int s1 = Mth.clamp(vx + (int) shimmer + 18, vx, vx + vw);
                if (s1 > s0) g.fill(s0, vy, s1, vy + vh, 0x99FFFFFF);
            }
        }

        // ---------- ตัวเลขเลือด ----------
        String hpText = fmt(b.syncedHp()) + " / " + fmt(max);
        int ty = vy + (veilMax > 0 ? 9 : 2);
        g.drawCenteredString(font, hpText, sw / 2 + shakeX, ty, 0xFFFFFFFF);
        if (veilMax > 0 && b.syncedVeil() > 0) {
            String vt = "VEIL " + fmt(b.syncedVeil());
            g.pose().pushPose();
            g.pose().translate(x0 + barW - barW / 8 + 4, vy - 1, 0);
            g.pose().scale(0.7f, 0.7f, 1f);
            g.drawString(font, vt, 0, 0, GOLD_LIGHT, true);
            g.pose().popPose();
        }
    }

    // ================================================================
    //  vignette แดง + หน้าจอมืดตอน Roar + แฟลช
    // ================================================================
    public static void renderVignette(ForgeGui gui, GuiGraphics g, float pt, int sw, int sh) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !KConfig.CLIENT.vignette.get()) return;
        float time = mc.level.getGameTime() + pt;
        float base = 0f;
        KesshuraEntity b = ClientBoss.current;
        if (b != null && b.syncedPhase() >= 5) base = 0.32f + 0.1f * Mth.sin(time * 0.12f);
        float dom = ClientBoss.domainFade(pt);
        if (dom > 0) base = Math.max(base, 0.45f * dom + 0.08f * Mth.sin(time * 0.2f) * dom);
        float roar = ClientVfx.roarAlpha(pt);
        float flash = ClientVfx.flashAlpha(pt);

        if (roar > 0.01f) {
            g.fill(0, 0, sw, sh, argb((int) (roar * 150), 0x000000)); // มืดลงชั่วขณะ
        }
        if (flash > 0.01f) {
            g.fill(0, 0, sw, sh, argb((int) (flash * 90), ClientVfx.flashColor()));
        }
        float v = Math.max(base, roar * 0.85f);
        if (v <= 0.01f) return;
        int n = 22;
        int thick = (int) (Math.min(sw, sh) * 0.22f);
        int step = Math.max(1, thick / n);
        for (int i = 0; i < n; i++) {
            float k = 1f - i / (float) n;
            int a = (int) (v * 255 * k * k);
            int col = argb(a, 0xB00010);
            g.fill(0, i * step, sw, (i + 1) * step, col);
            g.fill(0, sh - (i + 1) * step, sw, sh - i * step, col);
            g.fill(i * step, 0, (i + 1) * step, sh, col);
            g.fill(sw - (i + 1) * step, 0, sw - i * step, sh, col);
        }
    }
}
