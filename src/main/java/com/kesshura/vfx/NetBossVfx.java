package com.kesshura.vfx;

import com.kesshura.net.KNet;
import com.kesshura.net.VfxPacket;
import com.kesshura.net.VfxPacket.Kind;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** ตัวเรนเดอร์ค่าเริ่มต้น: แปลงคำสั่งเอฟเฟกต์เป็น VfxPacket ส่งเฉพาะผู้เล่นในระยะ */
public class NetBossVfx implements BossVfx {
    private static final double RANGE = 192.0;

    private void send(ServerLevel l, int kind, Vec3 p, float a, float b, float c, float d, int life, int color, double range) {
        KNet.sendNear(l, p, range, new VfxPacket(kind, p.x, p.y, p.z, a, b, c, d, life, color));
    }

    @Override
    public void rune(ServerLevel l, Vec3 pos, float radius, int life, int rgb) {
        send(l, Kind.RUNE, pos, radius, 0, 0, 0, life, rgb, RANGE);
    }

    @Override
    public void ring(ServerLevel l, Vec3 pos, float maxRadius, int life, int rgb) {
        send(l, Kind.RING, pos, maxRadius, 0, 0, 0, life, rgb, RANGE);
    }

    @Override
    public void line(ServerLevel l, Vec3 from, Vec3 to, float width, int life) {
        Vec3 d = to.subtract(from);
        send(l, Kind.LINE, from, (float) d.x, (float) d.y, (float) d.z, width, life, 0xFF2030, RANGE);
    }

    @Override
    public void slash(ServerLevel l, Vec3 pos, float yawDeg, float length, float width, int life) {
        send(l, Kind.SLASH, pos, yawDeg, length, width, 0, life, 0xFF3040, RANGE);
    }

    @Override
    public void spike(ServerLevel l, Vec3 pos, float height, float radius, int life) {
        send(l, Kind.SPIKE, pos, height, radius, 0, 0, life, 0xFF2030, RANGE);
    }

    @Override
    public void meteor(ServerLevel l, Vec3 target, float startHeight, float radius, int life) {
        send(l, Kind.METEOR, target, startHeight, radius, 0, 0, life, 0xFF4030, RANGE);
    }

    @Override
    public void wave(ServerLevel l, Vec3 start, double vx, double vz, float halfWidth, float height, int life) {
        send(l, Kind.WAVE, start, (float) vx, (float) vz, halfWidth, height, life, 0xFF1828, RANGE + 64);
    }

    @Override
    public void decal(ServerLevel l, Vec3 pos, float radius, int kind, int life) {
        send(l, Kind.DECAL, pos, radius, kind, 0, 0, life, 0xB01020, RANGE);
    }

    @Override
    public void burst(ServerLevel l, Vec3 pos, int count, float spread, int type, float up) {
        send(l, Kind.BURST, pos, count, spread, type, up, 0, 0, 128.0);
    }

    @Override
    public void shake(ServerLevel l, Vec3 pos, float intensity, int duration, float range) {
        send(l, Kind.SHAKE, pos, intensity, range, 0, 0, duration, 0, range + 8);
    }

    @Override
    public void roarScreen(ServerLevel l, Vec3 pos, float range, int duration) {
        send(l, Kind.ROAR_FX, pos, 0, 0, 0, 0, duration, 0, range);
    }

    @Override
    public void fist(ServerLevel l, Vec3 from, Vec3 vel, int life) {
        send(l, Kind.FIST, from, (float) vel.x, (float) vel.y, (float) vel.z, 0, life, 0xFF3040, 160.0);
    }

    @Override
    public void flash(ServerLevel l, Vec3 pos, float range, int rgb, int duration) {
        send(l, Kind.FLASH, pos, 0, 0, 0, 0, duration, rgb, range);
    }

    @Override
    public void domain(ServerLevel l, Vec3 center, boolean start, float radius) {
        if (start) {
            rune(l, center, radius * 1.6f, 140, 0xFF1020);
            rune(l, center, radius, 120, 0xFFC040);
            ring(l, center, radius * 2.5f, 50, 0xFF2030);
            flash(l, center, 160f, 0xFF1020, 40);
            shake(l, center, 2.0f, 40, 140f);
        } else {
            ring(l, center, radius * 2f, 40, 0xFFD060);
            flash(l, center, 160f, 0xFFFFFF, 20);
        }
    }
}
