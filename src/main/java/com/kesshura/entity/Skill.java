package com.kesshura.entity;

import com.kesshura.config.KConfig;

/**
 * สกิลทั้ง 12 ของ Kesshura
 * anim   = ชื่อ trigger ของ GeckoLib (animation.kesshura.<anim>)
 * minPhase = phase ต่ำสุดที่ใช้ได้ (ตามตาราง phase ในสเปกข้อ 6)
 * ticks  = ความยาวสกิลที่ความเร็วปกติ (SLASH/DOMAIN คำนวณความยาวจริงตอนใช้)
 */
public enum Skill {
    NONE("", 0, 1),
    BARRAGE("barrage", 1, 80),
    GRASP("grasp", 1, 70),
    SPIKES("spikes", 1, 100),
    ROAR("roar", 1, 70),
    METEOR("meteor", 2, 140),
    SEVERED("severed", 2, 70),
    RUSH("rush", 2, 50),
    SEA("sea", 3, 60),
    TSUNAMI("tsunami", 3, 70),
    SLASH("slash", 4, 65),
    FISTS("fists", 4, 105),
    DOMAIN("domain", 5, 200);

    public final String anim;
    public final int minPhase;
    public final int ticks;

    Skill(String anim, int minPhase, int ticks) {
        this.anim = anim;
        this.minPhase = minPhase;
        this.ticks = ticks;
    }

    /** คูลดาวน์ (tick) จาก config */
    public int cooldown() {
        var c = KConfig.COMMON;
        switch (this) {
            case BARRAGE: return c.barrageCd.get();
            case GRASP: return c.graspCd.get();
            case SPIKES: return c.spikeCd.get();
            case ROAR: return c.roarCd.get();
            case METEOR: return c.meteorCd.get();
            case SEVERED: return c.severedCd.get();
            case RUSH: return c.rushCd.get();
            case SEA: return c.seaCd.get();
            case TSUNAMI: return c.tsunamiCd.get();
            case SLASH: return c.slashCd.get();
            case FISTS: return c.fistCd.get();
            case DOMAIN: return c.domainCd.get();
            default: return 0;
        }
    }
}
