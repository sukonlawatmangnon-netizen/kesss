package com.kesshura.client;

import com.kesshura.entity.KesshuraEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/** เก็บบอสที่ใกล้ผู้เล่นที่สุดฝั่งไคลเอนต์ (ใช้กับหลอดเลือด, vignette, ท้องฟ้า Domain) */
public final class ClientBoss {
    private ClientBoss() {}

    public static KesshuraEntity current;
    /** 0..1 ความแดงของท้องฟ้า/หมอกตอน Crimson Domain (เปลี่ยนค่อยเป็นค่อยไป) */
    public static float domainFade;
    private static float lastDomainFade;

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            current = null;
            domainFade = 0;
            lastDomainFade = 0;
            return;
        }
        KesshuraEntity best = null;
        double bd = 200.0 * 200.0;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof KesshuraEntity k && k.isAlive()) {
                double d = k.distanceToSqr(mc.player);
                if (d < bd) {
                    bd = d;
                    best = k;
                }
            }
        }
        current = best;
        lastDomainFade = domainFade;
        boolean domain = best != null && best.hasFlag(KesshuraEntity.FLAG_DOMAIN) && bd < 170.0 * 170.0;
        domainFade = Mth.clamp(domainFade + (domain ? 0.03f : -0.03f), 0f, 1f);
    }

    public static float domainFade(float partialTick) {
        return Mth.lerp(partialTick, lastDomainFade, domainFade);
    }
}
