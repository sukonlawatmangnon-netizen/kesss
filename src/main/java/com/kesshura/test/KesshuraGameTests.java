package com.kesshura.test;

import com.kesshura.KesshuraMod;
import com.kesshura.entity.KesshuraEntity;
import com.kesshura.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * GameTest ของระบบกันดาเมจ (รันด้วย ./gradlew runGameTestServer)
 * template "empty" = data/kesshura/structures/empty.nbt (tools/AssetGenerator.java สร้างให้ตอน build)
 *
 * ครอบคลุม: ตีรัว 100-900 ทุก tick ไม่มีคูลดาวน์ จากผู้เล่นและเอนทิตีอื่น (ไก่), Damage Cap,
 * Bloodlust Adaptation, Blood Veil, phase + Blood Rebirth (ครบ 4 เกณฑ์), setHealth(), /kill, ภูมิคุ้มกัน
 */
@GameTestHolder(KesshuraMod.MOD_ID)
@PrefixGameTestTemplate(false)
public class KesshuraGameTests {
    private static final String TEMPLATE = "empty";

    private static KesshuraEntity spawnBoss(GameTestHelper h) {
        return h.spawn(ModRegistry.KESSHURA.get(), new BlockPos(10, 2, 10));
    }

    /** ตีรัวทุก tick: ผู้เล่นสลับกับไก่ ดาเมจสุ่ม 100-900 ไม่มีคูลดาวน์ 240 tick */
    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void damageSpamNoCooldown(GameTestHelper h) {
        KesshuraEntity boss = spawnBoss(h);
        Player player = h.makeMockPlayer();
        Chicken chicken = h.spawn(EntityType.CHICKEN, new BlockPos(3, 2, 3));
        RandomSource rnd = RandomSource.create(1234L);
        final double cap = boss.damageCap();
        final int ticks = 240;
        for (int t = 1; t <= ticks; t++) {
            final int tick = t;
            h.runAtTickTime(t, () -> {
                double before = boss.getCustomHealth();
                int maskBefore = boss.getRebirthMask();
                float dmg = 100 + rnd.nextInt(801);
                DamageSource src = (tick % 2 == 0)
                        ? h.getLevel().damageSources().playerAttack(player)
                        : h.getLevel().damageSources().mobAttack(chicken);
                boss.hurt(src, dmg);
                double after = boss.getCustomHealth();
                if (after < before - cap - 1.0E-6) {
                    h.fail("ดาเมจต่อครั้งเกิน Damage Cap: " + (before - after) + " > " + cap);
                }
                if (after > before && boss.getRebirthMask() == maskBefore) {
                    h.fail("เลือดเพิ่มโดยไม่มี Rebirth");
                }
                if (!boss.isAlive() || boss.getHealth() <= 0) {
                    h.fail("บอสตายจากการตีรัวทั้งที่เลือด custom ยังเหลือ");
                }
            });
        }
        h.runAtTickTime(ticks + 1, () -> {
            if (boss.getCustomHealth() >= boss.getCustomMaxHealth() && boss.getVeil() >= boss.getVeilMax()) {
                h.fail("บอสไม่เสียทั้งเลือดและโล่เลย แปลว่าระบบดาเมจไม่ทำงาน");
            }
            if (boss.getAdaptStacks() <= 0) h.fail("Bloodlust Adaptation ไม่ซ้อนชั้น");
            h.succeed();
        });
    }

    /** Damage Cap: ต่อให้ดาเมจมหาศาลก็เสียไม่เกินเพดาน และ NaN ถูกปฏิเสธ */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void damageCap(GameTestHelper h) {
        KesshuraEntity boss = spawnBoss(h);
        Player p = h.makeMockPlayer();
        DamageSource src = h.getLevel().damageSources().playerAttack(p);
        h.runAtTickTime(1, () -> {
            double cap = boss.damageCap();
            float[] values = {100f, 900f, 1.0E6f, Float.MAX_VALUE};
            for (float v : values) {
                boss.debugSetVeil(0);
                double before = boss.getCustomHealth();
                boss.hurt(src, v);
                double lost = before - boss.getCustomHealth();
                if (lost <= 0) h.fail("ดาเมจ " + v + " ไม่ลดเลือด");
                if (lost > cap + 1.0E-6) h.fail("ดาเมจ " + v + " เสีย " + lost + " เกิน cap " + cap);
            }
            if (boss.hurt(src, Float.NaN)) h.fail("ดาเมจ NaN ต้องถูกปฏิเสธ");
            h.succeed();
        });
    }

    /** Bloodlust Adaptation: ซ้อนสูงสุดตาม config และค่อยๆ รีเซ็ตเมื่อหยุดตี */
    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void bloodlustAdaptation(GameTestHelper h) {
        KesshuraEntity boss = spawnBoss(h);
        Player p = h.makeMockPlayer();
        DamageSource src = h.getLevel().damageSources().playerAttack(p);
        h.runAtTickTime(1, () -> {
            for (int i = 0; i < 100; i++) {
                boss.debugSetVeil(0);
                boss.hurt(src, 900f);
            }
            if (boss.getAdaptStacks() != boss.maxAdaptStacks()) h.fail("ชั้น adaptation ไม่ถึงสูงสุด: " + boss.getAdaptStacks());
            if (boss.currentResistance() > 0.60 + 1.0E-9) h.fail("resistance เกิน 60%");
        });
        h.runAtTickTime(200, () -> {
            if (boss.getAdaptStacks() >= boss.maxAdaptStacks()) h.fail("หยุดตีแล้ว adaptation ไม่ลดลง");
            h.succeed();
        });
    }

    /** Blood Veil: ต้องทำลายโล่ก่อนจึงลดเลือดจริง */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void bloodVeil(GameTestHelper h) {
        KesshuraEntity boss = spawnBoss(h);
        Player p = h.makeMockPlayer();
        DamageSource src = h.getLevel().damageSources().playerAttack(p);
        h.runAtTickTime(1, () -> {
            double hp0 = boss.getCustomHealth();
            double veil0 = boss.getVeil();
            boss.hurt(src, 900f);
            if (boss.getCustomHealth() != hp0) h.fail("โล่ต้องดูดซับดาเมจก่อน");
            if (boss.getVeil() >= veil0) h.fail("โล่ต้องลดลง");
            boss.debugSetVeil(10);
            double before = boss.getCustomHealth();
            boss.hurt(src, 900f);
            double lost = before - boss.getCustomHealth();
            if (boss.getVeil() != 0) h.fail("โล่ต้องแตก");
            if (lost <= 0 || lost >= boss.damageCap()) h.fail("ดาเมจที่เหลือหลังโล่แตกผิดปกติ: " + lost);
            h.succeed();
        });
    }

    /** phase 1-5 และ Blood Rebirth ที่ 75/50/25/10% ครั้งเดียวต่อเกณฑ์ */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void phasesAndRebirth(GameTestHelper h) {
        KesshuraEntity boss = spawnBoss(h);
        Player p = h.makeMockPlayer();
        DamageSource src = h.getLevel().damageSources().playerAttack(p);
        h.runAtTickTime(1, () -> {
            double max = boss.getCustomMaxHealth();
            double[] th = KesshuraEntity.REBIRTH_THRESHOLDS;
            for (int i = 0; i < th.length; i++) {
                boss.debugEndRebirth();
                boss.debugSetHealth(max * th[i] + 100);
                boss.debugSetVeil(0);
                int guard = 0;
                while ((boss.getRebirthMask() & (1 << i)) == 0 && guard++ < 60) {
                    boss.hurt(src, 900f);
                }
                if ((boss.getRebirthMask() & (1 << i)) == 0) h.fail("ไม่เกิด Rebirth ที่เกณฑ์ " + th[i]);
                if (!boss.isRebirthInvulnerable()) h.fail("Rebirth ต้องอมตะ");
                if (boss.getPhase() != i + 2) h.fail("phase ผิด: " + boss.getPhase() + " คาดหวัง " + (i + 2));
                if (boss.getVeil() < boss.getVeilMax()) h.fail("Blood Veil ต้องฟื้นเต็มทุก phase");
                if (boss.getCustomHealth() <= max * th[i]) h.fail("Rebirth ต้องฟื้นเลือดบางส่วน");
                double hp = boss.getCustomHealth();
                if (boss.hurt(src, 900f) || boss.getCustomHealth() != hp) h.fail("ช่วงอมตะต้องไม่โดนดาเมจ");
            }
            // ข้ามเกณฑ์ซ้ำ: ห้ามเกิด Rebirth อีก
            boss.debugEndRebirth();
            boss.debugSetHealth(max * 0.75 + 100);
            boss.debugSetVeil(0);
            boss.hurt(src, 900f);
            if (boss.isRebirthInvulnerable()) h.fail("แต่ละเกณฑ์ต้องทำงานครั้งเดียวต่อการต่อสู้");
            h.succeed();
        });
    }

    /** setHealth() ตรงๆ จากภายนอกต้องไม่ฆ่า/ไม่ปรับเลือด และ vanilla health สเกลตามสัดส่วน */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void setHealthGuard(GameTestHelper h) {
        KesshuraEntity boss = spawnBoss(h);
        h.runAtTickTime(1, () -> {
            double max = boss.getCustomMaxHealth();
            boss.setHealth(0f);
            boss.setHealth(1f);
            boss.heal(1.0E6f);
            if (!boss.isAlive()) h.fail("setHealth(0) ฆ่าบอสได้");
            if (boss.getCustomHealth() != max) h.fail("setHealth ภายนอกเปลี่ยนเลือด custom");
            if (boss.getHealth() <= 0) h.fail("vanilla health เป็น 0");
            boss.debugSetHealth(max * 0.5 + 1);
            double ratio = boss.getHealth() / boss.getMaxHealth();
            if (Math.abs(ratio - 0.5) > 0.01) h.fail("vanilla health ไม่สเกลตามสัดส่วน: " + ratio);
            h.succeed();
        });
    }

    /** ภูมิคุ้มกัน: ไฟ จมน้ำ พิษ วิเธอร์ แช่แข็ง ตก ฯลฯ + กันน็อกแบ็ก + เอฟเฟกต์ */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void immunities(GameTestHelper h) {
        KesshuraEntity boss = spawnBoss(h);
        h.runAtTickTime(1, () -> {
            DamageSources ds = h.getLevel().damageSources();
            DamageSource[] sources = {ds.onFire(), ds.inFire(), ds.lava(), ds.drown(), ds.wither(), ds.magic(),
                    ds.fall(), ds.cactus(), ds.freeze(), ds.inWall(), ds.starve()};
            double hp = boss.getCustomHealth();
            double veil = boss.getVeil();
            for (DamageSource s : sources) {
                boss.hurt(s, 1000f);
                if (boss.getCustomHealth() != hp || boss.getVeil() != veil) h.fail("ควรอมตะต่อ " + s.getMsgId());
            }
            if (boss.addEffect(new MobEffectInstance(MobEffects.POISON, 100))) h.fail("ติดพิษได้");
            if (boss.addEffect(new MobEffectInstance(MobEffects.WITHER, 100))) h.fail("ติดวิเธอร์ได้");
            if (boss.hasEffect(MobEffects.POISON)) h.fail("มีเอฟเฟกต์พิษ");
            Vec3 before = boss.getDeltaMovement();
            boss.knockback(3.0, 1.0, 1.0);
            if (!boss.getDeltaMovement().equals(before)) h.fail("น็อกแบ็กได้");
            boss.setSecondsOnFire(10);
            if (boss.isOnFire()) h.fail("ติดไฟได้");
            h.succeed();
        });
    }

    /** /kill (generic_kill) ฆ่าได้ตาม config และตกโลกตายได้ */
    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void killAndVoid(GameTestHelper h) {
        KesshuraEntity boss = spawnBoss(h);
        KesshuraEntity boss2 = h.spawn(ModRegistry.KESSHURA.get(), new BlockPos(10, 2, 10));
        h.runAtTickTime(1, () -> {
            boss.kill();
            boss2.hurt(h.getLevel().damageSources().fellOutOfWorld(), 4.0f);
        });
        h.runAtTickTime(3, () -> {
            if (!boss.isDeadOrDying()) h.fail("/kill ต้องฆ่าบอสได้ (allowKillCommand=true)");
            if (!boss2.isDeadOrDying()) h.fail("ตกโลกต้องทำให้บอสตายได้ (allowVoidDeath=true)");
            h.succeed();
        });
    }
}
