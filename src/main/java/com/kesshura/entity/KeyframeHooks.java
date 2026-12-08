package com.kesshura.entity;

import com.kesshura.config.KConfig;
import com.kesshura.registry.ModRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * ตัวจัดการ keyframe ของ GeckoLib (ผูกเสียง/particle กับจังหวะอนิเมชัน)
 * - sound_effects ในไฟล์ .animation.json: "kesshura:kesshura.slam|volume|pitch"
 * - timeline (custom instruction): "slam;" "arms;" "roar;" "dust;"
 * ใช้เฉพาะ Level.playLocalSound/addParticle ที่ปลอดภัยต่อ dedicated server (ไม่ทำอะไรบนเซิร์ฟเวอร์)
 */
final class KeyframeHooks {
    private KeyframeHooks() {}

    static void sound(Entity e, String data) {
        if (e == null || data == null || !e.level().isClientSide) return;
        String[] seg = data.split("\\|");
        ResourceLocation id = ResourceLocation.tryParse(seg[0].trim());
        if (id == null) return;
        SoundEvent se = ForgeRegistries.SOUND_EVENTS.getValue(id);
        if (se == null) return;
        float vol = 1.0f;
        float pitch = 1.0f;
        try {
            if (seg.length > 1) vol = Float.parseFloat(seg[1]);
            if (seg.length > 2) pitch = Float.parseFloat(seg[2]);
        } catch (NumberFormatException ignored) {
            // ใช้ค่าเริ่มต้น
        }
        e.level().playLocalSound(e.getX(), e.getY() + 4, e.getZ(), se, SoundSource.HOSTILE, vol * 3f, pitch, false);
    }

    static void instruction(Entity e, String data) {
        if (e == null || data == null || !e.level().isClientSide) return;
        Level lv = e.level();
        double q = KConfig.CLIENT.quality.get().factor;
        for (String tok : data.split(";")) {
            switch (tok.trim()) {
                case "slam": {
                    int n = (int) (16 * q);
                    for (int i = 0; i < n; i++) {
                        double a = lv.random.nextDouble() * Math.PI * 2;
                        double r = 3 + lv.random.nextDouble() * 9;
                        lv.addParticle(ModRegistry.BLOOD_CUBE.get(), e.getX() + Math.cos(a) * r, e.getY() + 0.3,
                                e.getZ() + Math.sin(a) * r, Math.cos(a) * 0.12, 0.25, Math.sin(a) * 0.12);
                    }
                    break;
                }
                case "arms": {
                    int n = (int) (10 * q);
                    for (int i = 0; i < n; i++) {
                        lv.addParticle(ModRegistry.BLOOD_SPARK.get(), e.getX() + (lv.random.nextDouble() - 0.5) * 10,
                                e.getY() + 3 + lv.random.nextDouble() * 8, e.getZ() + (lv.random.nextDouble() - 0.5) * 10,
                                0, 0.05, 0);
                    }
                    break;
                }
                case "roar": {
                    int n = (int) (18 * q);
                    for (int i = 0; i < n; i++) {
                        double a = lv.random.nextDouble() * Math.PI * 2;
                        lv.addParticle(ModRegistry.BLOOD_SMOKE.get(), e.getX(), e.getY() + 10.5, e.getZ(),
                                Math.cos(a) * 0.25, 0.04, Math.sin(a) * 0.25);
                    }
                    break;
                }
                case "dust": {
                    int n = (int) (8 * q);
                    for (int i = 0; i < n; i++) {
                        lv.addParticle(ModRegistry.BLOOD_SMOKE.get(), e.getX() + (lv.random.nextDouble() - 0.5) * 6,
                                e.getY() + 0.2, e.getZ() + (lv.random.nextDouble() - 0.5) * 6, 0, 0.06, 0);
                    }
                    break;
                }
                default:
                    break;
            }
        }
    }
}
