package com.kesshura.event;

import com.kesshura.KesshuraMod;
import com.kesshura.block.BlockBreakQueue;
import com.kesshura.entity.BloodArmEntity;
import com.kesshura.entity.KesshuraEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Event handler ฝั่งเซิร์ฟเวอร์ (forge bus)
 * จุดตัดสินดาเมจหลักอยู่ใน KesshuraEntity.hurt()/actuallyHurt()
 * ที่นี่เป็น "ชั้นเสริม" สำหรับกรณีที่ม็อดอื่นยิง event หรือเรียก hook เอง
 */
@Mod.EventBusSubscriber(modid = KesshuraMod.MOD_ID)
public final class KesshuraEvents {
    private KesshuraEvents() {}

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase == TickEvent.Phase.END) {
            BlockBreakQueue.tick(e.getServer());
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel sl) {
            BlockBreakQueue.clear(sl);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent e) {
        BlockBreakQueue.clearAll();
    }

    /** ชั้นเสริม: ยกเลิกการโจมตีจากแหล่งที่บอสอมตะ (ไฟ จมน้ำ พิษ วิเธอร์ ฯลฯ) */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttack(LivingAttackEvent e) {
        if (e.getEntity() instanceof KesshuraEntity boss && boss.isImmuneToSource(e.getSource())) {
            e.setCanceled(true);
        } else if (e.getEntity() instanceof BloodArmEntity arm && arm.isImmuneToSource(e.getSource())) {
            e.setCanceled(true);
        }
    }

    /** ชั้นเสริม: ถ้ามีใครเรียก LivingHurtEvent กับบอส ให้จำกัดดาเมจตาม Damage Cap */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHurt(LivingHurtEvent e) {
        if (e.getEntity() instanceof KesshuraEntity boss) {
            e.setAmount((float) Math.min(e.getAmount(), boss.damageCap()));
        }
    }

    /** กันม็อดอื่นเรียก die() ตรงๆ ขณะที่เลือด custom ยังเหลือ */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeath(LivingDeathEvent e) {
        if (e.getEntity() instanceof KesshuraEntity boss && !boss.isDeathAllowed()) {
            e.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onKnockback(LivingKnockBackEvent e) {
        if (e.getEntity() instanceof KesshuraEntity || e.getEntity() instanceof BloodArmEntity) {
            e.setCanceled(true); // กันน็อกแบ็ก 100%
        }
    }

    /** เอฟเฟกต์ลบ/บวกทุกชนิดใช้กับบอสไม่ได้ */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEffect(MobEffectEvent.Applicable e) {
        if (e.getEntity() instanceof KesshuraEntity || e.getEntity() instanceof BloodArmEntity) {
            e.setResult(Event.Result.DENY);
        }
    }
}
