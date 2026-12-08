package com.kesshura.config;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import org.apache.commons.lang3.tuple.Pair;

/**
 * ค่า config ทั้งหมดของม็อด
 * - COMMON  -> config/kesshura-common.toml  (เกมเพลย์ทั้งหมด: เลือด, กันดาเมจ, สกิล, ทำลายบล็อก)
 * - CLIENT  -> config/kesshura-client.toml  (คุณภาพเอฟเฟกต์, เพดาน particle, screen shake)
 * ตัวเลขทุกตัวของบอสอยู่ที่นี่ ไม่มีค่า hardcode ในตรรกะสกิล
 */
public final class KConfig {
    public static final Common COMMON;
    public static final ForgeConfigSpec COMMON_SPEC;
    public static final Client CLIENT;
    public static final ForgeConfigSpec CLIENT_SPEC;

    static {
        Pair<Common, ForgeConfigSpec> c = new ForgeConfigSpec.Builder().configure(Common::new);
        COMMON = c.getLeft();
        COMMON_SPEC = c.getRight();
        Pair<Client, ForgeConfigSpec> k = new ForgeConfigSpec.Builder().configure(Client::new);
        CLIENT = k.getLeft();
        CLIENT_SPEC = k.getRight();
    }

    private KConfig() {}

    public static void register() {
        ModLoadingContext ctx = ModLoadingContext.get();
        ctx.registerConfig(ModConfig.Type.COMMON, COMMON_SPEC, "kesshura-common.toml");
        ctx.registerConfig(ModConfig.Type.CLIENT, CLIENT_SPEC, "kesshura-client.toml");
    }

    /** คุณภาพเอฟเฟกต์: ตัวคูณจำนวน particle */
    public enum Quality {
        LOW(0.35), MEDIUM(0.7), HIGH(1.0);
        public final double factor;
        Quality(double f) { this.factor = f; }
    }

    public static final class Client {
        public final ForgeConfigSpec.EnumValue<Quality> quality;
        public final ForgeConfigSpec.IntValue particleCap;
        public final ForgeConfigSpec.IntValue maxVfx;
        public final ForgeConfigSpec.BooleanValue screenShake;
        public final ForgeConfigSpec.DoubleValue screenShakeScale;
        public final ForgeConfigSpec.BooleanValue vignette;
        public final ForgeConfigSpec.BooleanValue bossBar;

        Client(ForgeConfigSpec.Builder b) {
            b.push("effects");
            quality = b.comment("คุณภาพเอฟเฟกต์ LOW / MEDIUM / HIGH (ตัวคูณจำนวน particle)")
                    .defineEnum("quality", Quality.HIGH);
            particleCap = b.comment("เพดานจำนวน particle ของม็อดที่มีอยู่พร้อมกัน")
                    .defineInRange("particleCap", 1800, 50, 20000);
            maxVfx = b.comment("เพดานจำนวนเอฟเฟกต์ quad (วงเวท/คลื่น/หนาม) พร้อมกัน")
                    .defineInRange("maxVfx", 160, 10, 2000);
            screenShake = b.comment("เปิด/ปิดหน้าจอสั่น").define("screenShake", true);
            screenShakeScale = b.comment("ความแรงหน้าจอสั่น").defineInRange("screenShakeScale", 1.0, 0.0, 3.0);
            vignette = b.comment("เปิด/ปิด vignette แดง (phase 5 / Roar / Domain)").define("vignette", true);
            bossBar = b.comment("ใช้หลอดเลือดกำหนดเอง").define("customBossBar", true);
            b.pop();
        }
    }

    public static final class Common {
        // ---------- เลือดและกันดาเมจ ----------
        public final ForgeConfigSpec.DoubleValue maxHealth;
        public final ForgeConfigSpec.DoubleValue damageCapPercent;
        public final ForgeConfigSpec.DoubleValue adaptMaxResistance;
        public final ForgeConfigSpec.DoubleValue adaptPerStack;
        public final ForgeConfigSpec.IntValue adaptDecayDelayTicks;
        public final ForgeConfigSpec.IntValue adaptDecayIntervalTicks;
        public final ForgeConfigSpec.DoubleValue veilPercent;
        public final ForgeConfigSpec.DoubleValue rebirthHealPercent;
        public final ForgeConfigSpec.IntValue rebirthInvulnTicks;
        public final ForgeConfigSpec.DoubleValue rebirthShockRadius;
        public final ForgeConfigSpec.DoubleValue rebirthShockDamage;
        public final ForgeConfigSpec.DoubleValue lifestealPerDamage;
        public final ForgeConfigSpec.IntValue enrageSeconds;
        public final ForgeConfigSpec.DoubleValue enrageBonus;
        public final ForgeConfigSpec.BooleanValue allowKillCommand;
        public final ForgeConfigSpec.BooleanValue allowVoidDeath;
        public final ForgeConfigSpec.BooleanValue allowExternalSetHealthKill;
        public final ForgeConfigSpec.IntValue resetSeconds;
        public final ForgeConfigSpec.DoubleValue globalDamageMultiplier;
        public final ForgeConfigSpec.DoubleValue arenaRadius;
        public final ForgeConfigSpec.IntValue skillGapTicks;
        public final ForgeConfigSpec.DoubleValue phase4Speed;
        public final ForgeConfigSpec.DoubleValue phase5Speed;
        public final ForgeConfigSpec.DoubleValue walkSpeed;

        // ---------- การทำลายบล็อก ----------
        public final ForgeConfigSpec.BooleanValue blockBreakEnabled;
        public final ForgeConfigSpec.BooleanValue respectMobGriefing;
        public final ForgeConfigSpec.IntValue blocksPerTick;
        public final ForgeConfigSpec.BooleanValue dropBlocks;
        public final ForgeConfigSpec.BooleanValue breakBlockEntities;
        public final ForgeConfigSpec.IntValue maxQueue;

        // ---------- สกิล ----------
        public final ForgeConfigSpec.DoubleValue barrageDamage, barrageRadius, barrageCrater;
        public final ForgeConfigSpec.IntValue barrageCd;
        public final ForgeConfigSpec.DoubleValue rushDamage, rushDistance, rushWidth, rushTunnel;
        public final ForgeConfigSpec.IntValue rushCd;
        public final ForgeConfigSpec.DoubleValue slashDamage, slashLength, slashWidth;
        public final ForgeConfigSpec.IntValue slashDepth, slashCd;
        public final ForgeConfigSpec.DoubleValue spikeDamage, spikeRadius;
        public final ForgeConfigSpec.IntValue spikeCd;
        public final ForgeConfigSpec.DoubleValue meteorDamage, meteorRadius, meteorCrater;
        public final ForgeConfigSpec.IntValue meteorCount, meteorCd;
        public final ForgeConfigSpec.DoubleValue tsunamiDamage, tsunamiHeight, tsunamiSpeed;
        public final ForgeConfigSpec.IntValue tsunamiCd;
        public final ForgeConfigSpec.DoubleValue graspDamage;
        public final ForgeConfigSpec.IntValue graspDuration, graspCd;
        public final ForgeConfigSpec.DoubleValue graspArmHealth;
        public final ForgeConfigSpec.DoubleValue fistDamage;
        public final ForgeConfigSpec.IntValue fistCd;
        public final ForgeConfigSpec.DoubleValue handHealth, handDamage, handHealPercentPerSecond;
        public final ForgeConfigSpec.IntValue severedCd;
        public final ForgeConfigSpec.DoubleValue seaRadius, seaDamage;
        public final ForgeConfigSpec.IntValue seaDuration, seaSlowAmplifier, seaCd;
        public final ForgeConfigSpec.DoubleValue roarRadius, roarDamage;
        public final ForgeConfigSpec.IntValue roarCd;
        public final ForgeConfigSpec.DoubleValue pillarHealth, domainUltimateDamage, domainBreakDamagePercent;
        public final ForgeConfigSpec.IntValue domainDuration, domainCd, domainStunTicks;

        Common(ForgeConfigSpec.Builder b) {
            b.push("health");
            maxHealth = b.comment("เลือดสูงสุดของบอส (custom health pool, double ฝั่งเซิร์ฟเวอร์)")
                    .defineInRange("maxHealth", 500000.0, 1.0, 1.0e9);
            damageCapPercent = b.comment("Damage Cap: ดาเมจต่อครั้งสูงสุด เป็น % ของเลือดสูงสุด (0.05 = 0.05%)")
                    .defineInRange("damageCapPercent", 0.05, 0.0001, 100.0);
            adaptMaxResistance = b.comment("Bloodlust Adaptation: resistance สูงสุด (0.6 = 60%)")
                    .defineInRange("adaptMaxResistance", 0.60, 0.0, 0.95);
            adaptPerStack = b.comment("resistance ที่เพิ่มต่อการโดนตี 1 ครั้ง (ซ้อนทีละชั้น)")
                    .defineInRange("adaptPerStack", 0.02, 0.001, 1.0);
            adaptDecayDelayTicks = b.comment("หยุดตีกี่ tick แล้วเริ่มรีเซ็ต (60 = 3 วินาที)")
                    .defineInRange("adaptDecayDelayTicks", 60, 0, 6000);
            adaptDecayIntervalTicks = b.comment("ลด 1 ชั้นทุกกี่ tick หลังพ้นช่วงรอ")
                    .defineInRange("adaptDecayIntervalTicks", 5, 1, 600);
            veilPercent = b.comment("Blood Veil: โล่ดูดซับ เป็น % ของเลือดสูงสุด ฟื้นเต็มทุก phase")
                    .defineInRange("veilPercent", 4.0, 0.0, 100.0);
            rebirthHealPercent = b.comment("Blood Rebirth: ฟื้นเลือด % ของเลือดสูงสุด")
                    .defineInRange("rebirthHealPercent", 2.0, 0.0, 50.0);
            rebirthInvulnTicks = b.comment("Blood Rebirth: อมตะกี่ tick (100 = 5 วินาที)")
                    .defineInRange("rebirthInvulnTicks", 100, 0, 2400);
            rebirthShockRadius = b.comment("Blood Rebirth: รัศมีคลื่นกระแทก")
                    .defineInRange("rebirthShockRadius", 30.0, 1.0, 200.0);
            rebirthShockDamage = b.comment("Blood Rebirth: ดาเมจคลื่นกระแทก")
                    .defineInRange("rebirthShockDamage", 60.0, 0.0, 10000.0);
            lifestealPerDamage = b.comment("Lifesteal: บอสฟื้นเลือดกี่หน่วยต่อ 1 ดาเมจที่ทำโดนผู้เล่น")
                    .defineInRange("lifestealPerDamage", 20.0, 0.0, 100000.0);
            enrageSeconds = b.comment("Enrage: สู้เกินกี่วินาทีดาเมจบอสเพิ่ม (900 = 15 นาที)")
                    .defineInRange("enrageSeconds", 900, 10, 86400);
            enrageBonus = b.comment("Enrage: ดาเมจเพิ่มเท่าไร (1.0 = +100%)")
                    .defineInRange("enrageBonus", 1.0, 0.0, 20.0);
            allowKillCommand = b.comment("ให้ /kill ฆ่าบอสได้ (ดาเมจ generic_kill ที่ข้าม invulnerability)")
                    .define("allowKillCommand", true);
            allowVoidDeath = b.comment("ให้บอสตายเมื่อตกนอกโลก (void)")
                    .define("allowVoidDeath", true);
            allowExternalSetHealthKill = b.comment("ให้ม็อดอื่นฆ่าบอสด้วย setHealth(<=0) ตรงๆ (ปกติถูกบล็อก)")
                    .define("allowExternalSetHealthKill", false);
            resetSeconds = b.comment("ไม่มีผู้เล่นในระยะกี่วินาที บอสรีเซ็ตการต่อสู้ (เลือดเต็ม/ล้าง Rebirth)")
                    .defineInRange("resetSeconds", 45, 5, 3600);
            globalDamageMultiplier = b.comment("ตัวคูณดาเมจของบอสทั้งหมด")
                    .defineInRange("globalDamageMultiplier", 1.0, 0.0, 100.0);
            arenaRadius = b.comment("รัศมีสนาม (ใช้กับ Blood Tsunami)")
                    .defineInRange("arenaRadius", 40.0, 10.0, 200.0);
            skillGapTicks = b.comment("เวลาพักระหว่างสกิล (tick) ที่ phase 1-3")
                    .defineInRange("skillGapTicks", 40, 0, 1200);
            phase4Speed = b.comment("ตัวคูณความเร็วโจมตี phase 4").defineInRange("phase4Speed", 1.5, 1.0, 5.0);
            phase5Speed = b.comment("ตัวคูณความเร็วโจมตี phase 5").defineInRange("phase5Speed", 1.8, 1.0, 5.0);
            walkSpeed = b.comment("ความเร็วเดินของบอส (บล็อก/tick)").defineInRange("walkSpeed", 0.4, 0.0, 3.0);
            b.pop();

            b.push("blocks");
            blockBreakEnabled = b.comment("เปิด/ปิดการทำลายบล็อกของสกิลทั้งหมด").define("blockBreakEnabled", true);
            respectMobGriefing = b.comment("เคารพ gamerule mobGriefing").define("respectMobGriefing", true);
            blocksPerTick = b.comment("จำนวนบล็อกที่ทำลายได้สูงสุดต่อ tick").defineInRange("blocksPerTick", 200, 1, 20000);
            dropBlocks = b.comment("บล็อกที่ถูกทำลายดรอปไอเท็มหรือไม่").define("dropBlocks", false);
            breakBlockEntities = b.comment("ทำลายบล็อกที่มี block entity (หีบ ฯลฯ) หรือไม่").define("breakBlockEntities", false);
            maxQueue = b.comment("เพดานขนาดคิวทำลายบล็อกต่อมิติ (กัน memory พอง)").defineInRange("maxQueue", 300000, 1000, 5000000);
            b.pop();

            b.push("skill_four_arm_barrage");
            barrageDamage = b.defineInRange("damage", 60.0, 0.0, 100000.0);
            barrageRadius = b.defineInRange("shockRadius", 9.0, 1.0, 100.0);
            barrageCrater = b.defineInRange("craterRadius", 5.0, 0.0, 30.0);
            barrageCd = b.comment("คูลดาวน์ (tick)").defineInRange("cooldownTicks", 160, 0, 100000);
            b.pop();

            b.push("skill_crimson_rush");
            rushDamage = b.defineInRange("damage", 80.0, 0.0, 100000.0);
            rushDistance = b.defineInRange("distance", 30.0, 5.0, 120.0);
            rushWidth = b.defineInRange("width", 4.0, 1.0, 30.0);
            rushTunnel = b.defineInRange("tunnelRadius", 4.0, 0.0, 15.0);
            rushCd = b.defineInRange("cooldownTicks", 200, 0, 100000);
            b.pop();

            b.push("skill_blood_moon_slash");
            slashDamage = b.defineInRange("damage", 90.0, 0.0, 100000.0);
            slashLength = b.defineInRange("length", 40.0, 5.0, 150.0);
            slashWidth = b.defineInRange("width", 12.0, 2.0, 60.0);
            slashDepth = b.comment("ความลึกร่อง (บล็อก)").defineInRange("grooveDepth", 4, 0, 20);
            slashCd = b.defineInRange("cooldownTicks", 240, 0, 100000);
            b.pop();

            b.push("skill_crimson_spikes");
            spikeDamage = b.defineInRange("damage", 50.0, 0.0, 100000.0);
            spikeRadius = b.defineInRange("radius", 2.2, 0.5, 20.0);
            spikeCd = b.defineInRange("cooldownTicks", 140, 0, 100000);
            b.pop();

            b.push("skill_blood_meteor");
            meteorDamage = b.defineInRange("damage", 110.0, 0.0, 100000.0);
            meteorRadius = b.defineInRange("blastRadius", 6.0, 1.0, 50.0);
            meteorCrater = b.defineInRange("craterRadius", 4.0, 0.0, 30.0);
            meteorCount = b.defineInRange("count", 8, 1, 60);
            meteorCd = b.defineInRange("cooldownTicks", 300, 0, 100000);
            b.pop();

            b.push("skill_blood_tsunami");
            tsunamiDamage = b.defineInRange("damage", 100.0, 0.0, 100000.0);
            tsunamiHeight = b.comment("ความสูงคลื่น: ยืนสูงกว่าพื้นสนามเท่านี้ขึ้นไปจึงปลอดภัย")
                    .defineInRange("height", 3.0, 1.0, 20.0);
            tsunamiSpeed = b.comment("ความเร็วคลื่น (บล็อก/tick)").defineInRange("speed", 1.0, 0.2, 5.0);
            tsunamiCd = b.defineInRange("cooldownTicks", 400, 0, 100000);
            b.pop();

            b.push("skill_crimson_grasp");
            graspDamage = b.comment("ดาเมจบีบต่อครั้ง (ทุก 10 tick)").defineInRange("damagePerSqueeze", 15.0, 0.0, 100000.0);
            graspDuration = b.comment("ระยะบีบสูงสุด (tick)").defineInRange("squeezeTicks", 100, 10, 2000);
            graspArmHealth = b.comment("เลือดแขนที่คว้า (ตีให้ตายเพื่อหลุด)").defineInRange("armHealth", 300.0, 1.0, 1.0e7);
            graspCd = b.defineInRange("cooldownTicks", 260, 0, 100000);
            b.pop();

            b.push("skill_thousand_fists");
            fistDamage = b.defineInRange("damage", 35.0, 0.0, 100000.0);
            fistCd = b.defineInRange("cooldownTicks", 300, 0, 100000);
            b.pop();

            b.push("skill_severed_hands");
            handHealth = b.defineInRange("handHealth", 2500.0, 1.0, 1.0e7);
            handDamage = b.defineInRange("handDamage", 40.0, 0.0, 100000.0);
            handHealPercentPerSecond = b.comment("บอสฟื้น % เลือดสูงสุดต่อวินาที ต่อมือที่ยังไม่ตาย")
                    .defineInRange("healPercentPerSecondPerHand", 0.05, 0.0, 10.0);
            severedCd = b.defineInRange("cooldownTicks", 700, 0, 100000);
            b.pop();

            b.push("skill_blood_sea");
            seaRadius = b.defineInRange("radius", 18.0, 3.0, 100.0);
            seaDamage = b.comment("ดาเมจต่อครั้ง (ทุก 10 tick)").defineInRange("damagePerPulse", 12.0, 0.0, 100000.0);
            seaDuration = b.defineInRange("durationTicks", 200, 20, 6000);
            seaSlowAmplifier = b.defineInRange("slownessAmplifier", 2, 0, 6);
            seaCd = b.defineInRange("cooldownTicks", 500, 0, 100000);
            b.pop();

            b.push("skill_asura_roar");
            roarRadius = b.defineInRange("radius", 32.0, 3.0, 200.0);
            roarDamage = b.defineInRange("damage", 50.0, 0.0, 100000.0);
            roarCd = b.defineInRange("cooldownTicks", 360, 0, 100000);
            b.pop();

            b.push("skill_crimson_domain");
            pillarHealth = b.comment("เลือดเสาเลือดแต่ละต้น").defineInRange("pillarHealth", 6000.0, 1.0, 1.0e8);
            domainDuration = b.comment("เวลาทำลายเสา (tick) 400 = 20 วินาที").defineInRange("durationTicks", 400, 20, 12000);
            domainUltimateDamage = b.comment("ดาเมจไม้ตายถ้าทำลายเสาไม่ทัน").defineInRange("ultimateDamage", 500.0, 0.0, 1.0e6);
            domainBreakDamagePercent = b.comment("เลือดบอสที่เสียเมื่อเสาถูกทำลายครบ (% ของเลือดสูงสุด)")
                    .defineInRange("breakDamagePercent", 3.0, 0.0, 50.0);
            domainStunTicks = b.comment("บอสมึนงงกี่ tick เมื่อ Domain ถูกทำลาย").defineInRange("stunTicks", 100, 0, 2400);
            domainCd = b.defineInRange("cooldownTicks", 1800, 0, 100000);
            b.pop();
        }
    }
}
