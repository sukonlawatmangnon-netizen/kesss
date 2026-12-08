package com.kesshura.vfx;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Interface กลางของเอฟเฟกต์บอส: ตรรกะสกิลเรียกเฉพาะ interface นี้เท่านั้น
 * ตัวเรนเดอร์ปัจจุบัน = NetBossVfx (ส่ง packet ไปให้ไคลเอนต์วาดด้วย quad/particle กำหนดเอง)
 * ในอนาคตหากต้องการใช้ Effekseer (AAA Particles) ให้เขียน BossVfx อีกตัวแล้วเรียก BossVfx.set(...)
 * โดยไม่ต้องแก้ตรรกะสกิลใดๆ โดยเฉพาะท่าไม้ตาย Crimson Domain (ดู domain())
 */
public interface BossVfx {
    /** วงเวทบนพื้น (ใช้เป็น telegraph) */
    void rune(ServerLevel l, Vec3 pos, float radius, int life, int rgb);

    /** วงแหวนคลื่นกระแทก */
    void ring(ServerLevel l, Vec3 pos, float maxRadius, int life, int rgb);

    /** แถบ telegraph จาก from ไป to */
    void line(ServerLevel l, Vec3 from, Vec3 to, float width, int life);

    /** รอยฟันพระจันทร์เลือด */
    void slash(ServerLevel l, Vec3 pos, float yawDeg, float length, float width, int life);

    /** หนามเลือดพุ่งจากพื้น */
    void spike(ServerLevel l, Vec3 pos, float height, float radius, int life);

    /** อุกกาบาตเลือด (ตกลงจุด target ใน life tick) */
    void meteor(ServerLevel l, Vec3 target, float startHeight, float radius, int life);

    /** คลื่นเลือด */
    void wave(ServerLevel l, Vec3 start, double vx, double vz, float halfWidth, float height, int life);

    /** รอยบนพื้น: kind 0 = รอยเลือด, 1 = ทะเลเลือด */
    void decal(ServerLevel l, Vec3 pos, float radius, int kind, int life);

    /** ระเบิด particle: type 0 ประกาย, 1 ลูกบาศก์เลือด, 2 ควันเลือด */
    void burst(ServerLevel l, Vec3 pos, int count, float spread, int type, float up);

    /** หน้าจอสั่น (ลดตามระยะ ฝั่งไคลเอนต์) */
    void shake(ServerLevel l, Vec3 pos, float intensity, int duration, float range);

    /** หน้าจอมืด + vignette ตอน Roar */
    void roarScreen(ServerLevel l, Vec3 pos, float range, int duration);

    /** หมัดเลือด (ภาพ) */
    void fist(ServerLevel l, Vec3 from, Vec3 velPerTick, int life);

    /** แฟลชหน้าจอ (Rebirth) */
    void flash(ServerLevel l, Vec3 pos, float range, int rgb, int duration);

    /**
     * ท่าไม้ตาย Crimson Domain: จุดเดียวที่ตัวเรนเดอร์สลับได้ (เช่นเป็น Effekseer)
     * ค่าเริ่มต้น: วงเวทใหญ่ + วงแหวน + แฟลช แล้วฝั่งไคลเอนต์เปลี่ยนฟ้าแดงจาก flag ของเอนทิตี
     */
    void domain(ServerLevel l, Vec3 center, boolean start, float radius);

    static BossVfx get() {
        return Holder.impl;
    }

    static void set(BossVfx v) {
        Holder.impl = v;
    }

    final class Holder {
        static volatile BossVfx impl = new NetBossVfx();

        private Holder() {}
    }
}
