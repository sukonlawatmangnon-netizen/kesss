package com.kesshura.client;

import com.kesshura.KesshuraMod;
import com.kesshura.config.KConfig;
import com.kesshura.net.VfxPacket;
import com.kesshura.net.VfxPacket.Kind;
import com.kesshura.registry.ModRegistry;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * ระบบเอฟเฟกต์ฝั่งไคลเอนต์ (ตัวรับ VfxPacket)
 *  - เอฟเฟกต์ quad กำหนดเอง: วงเวท (rune), วงแหวนคลื่นกระแทก, แถบ telegraph, รอยฟันพระจันทร์เลือด,
 *    หนามเลือด, อุกกาบาต, คลื่นเลือด, รอยพื้น/ทะเลเลือด, หมัดเลือด ด้วย texture ที่สร้างเองทั้งหมด
 *  - ระเบิด particle (ประกาย/ลูกบาศก์/ควัน) ปรับตามคุณภาพ low/medium/high และเพดานจำนวน
 *  - screen shake (ลดตามระยะ), หน้าจอมืดตอน Roar, แฟลช
 */
public final class ClientVfx {
    private ClientVfx() {}

    private static ResourceLocation tex(String n) {
        return new ResourceLocation(KesshuraMod.MOD_ID, "textures/vfx/" + n + ".png");
    }

    private static final ResourceLocation T_RUNE = tex("rune_circle");
    private static final ResourceLocation T_RING = tex("ring");
    private static final ResourceLocation T_LINE = tex("line");
    private static final ResourceLocation T_SLASH = tex("slash");
    private static final ResourceLocation T_SPIKE = tex("spike");
    private static final ResourceLocation T_METEOR = tex("meteor");
    private static final ResourceLocation T_WAVE = tex("wave");
    private static final ResourceLocation T_SPLAT = tex("splat");
    private static final ResourceLocation T_SEA = tex("blood_sea");

    private static final float[] STD_UV = {0, 0, 1, 0, 1, 1, 0, 1};
    private static final RandomSource RND = RandomSource.create();

    private static final class Fx {
        final int kind;
        final double x, y, z;
        final float a, b, c, d;
        final int life;
        final int color;
        final float seed;
        int age;

        Fx(VfxPacket p) {
            kind = p.kind;
            x = p.x;
            y = p.y;
            z = p.z;
            a = p.a;
            b = p.b;
            c = p.c;
            d = p.d;
            life = Math.max(1, p.life);
            color = p.color;
            seed = RND.nextFloat();
        }
    }

    private static final class Shake {
        final double x, y, z;
        final float intensity, range;
        final int life;
        int age;

        Shake(VfxPacket p) {
            x = p.x;
            y = p.y;
            z = p.z;
            intensity = p.a;
            range = Math.max(1f, p.b);
            life = Math.max(1, p.life);
        }
    }

    private static final List<Fx> FX = new ArrayList<>();
    private static final List<Shake> SHAKES = new ArrayList<>();
    private static int roarTicks, roarMax = 1;
    private static int flashTicks, flashMax = 1, flashColor;

    public static void clear() {
        FX.clear();
        SHAKES.clear();
        roarTicks = 0;
        flashTicks = 0;
        com.kesshura.client.particle.BloodParticle.live = 0;
    }

    // ================================================================
    //  รับ packet
    // ================================================================
    public static void handle(VfxPacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        switch (p.kind) {
            case Kind.BURST:
                burst(p.x, p.y, p.z, p.a, p.b, (int) p.c, p.d);
                break;
            case Kind.SHAKE:
                if (KConfig.CLIENT.screenShake.get() && SHAKES.size() < 16) SHAKES.add(new Shake(p));
                break;
            case Kind.ROAR_FX:
                roarTicks = Math.max(1, p.life);
                roarMax = roarTicks;
                break;
            case Kind.FLASH:
                flashTicks = Math.max(1, p.life);
                flashMax = flashTicks;
                flashColor = p.color;
                break;
            default:
                if (FX.size() < KConfig.CLIENT.maxVfx.get()) FX.add(new Fx(p));
                break;
        }
    }

    // ================================================================
    //  particle
    // ================================================================
    private static double quality() {
        return KConfig.CLIENT.quality.get().factor;
    }

    private static void spawn(ParticleOptions type, double x, double y, double z, double vx, double vy, double vz) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) mc.level.addParticle(type, true, x, y, z, vx, vy, vz);
    }

    private static ParticleOptions typeOf(int t) {
        return t == 1 ? ModRegistry.BLOOD_CUBE.get() : t == 2 ? ModRegistry.BLOOD_SMOKE.get() : ModRegistry.BLOOD_SPARK.get();
    }

    private static void burst(double x, double y, double z, float count, float spread, int type, float up) {
        int n = (int) Math.ceil(count * quality());
        ParticleOptions t = typeOf(type);
        for (int i = 0; i < n; i++) {
            double ax = RND.nextDouble() * Math.PI * 2;
            double r = RND.nextDouble();
            double sp = 0.05 + r * spread * 0.1;
            spawn(t, x + (RND.nextDouble() - 0.5) * spread * 0.4, y, z + (RND.nextDouble() - 0.5) * spread * 0.4,
                    Math.cos(ax) * sp, up * (0.3 + RND.nextDouble()), Math.sin(ax) * sp);
        }
    }

    // ================================================================
    //  tick
    // ================================================================
    public static void tick() {
        for (Iterator<Fx> it = FX.iterator(); it.hasNext(); ) {
            Fx f = it.next();
            f.age++;
            if (f.age >= f.life) {
                it.remove();
                continue;
            }
            trail(f);
        }
        for (Iterator<Shake> it = SHAKES.iterator(); it.hasNext(); ) {
            Shake s = it.next();
            if (++s.age >= s.life) it.remove();
        }
        if (roarTicks > 0) roarTicks--;
        if (flashTicks > 0) flashTicks--;
    }

    private static void trail(Fx f) {
        double q = quality();
        switch (f.kind) {
            case Kind.METEOR: {
                Vec3 p = meteorPos(f, 0f);
                int n = (int) Math.ceil(3 * q);
                for (int i = 0; i < n; i++) {
                    spawn(ModRegistry.BLOOD_SPARK.get(), p.x + (RND.nextDouble() - 0.5), p.y + (RND.nextDouble() - 0.5), p.z + (RND.nextDouble() - 0.5),
                            0, 0.05, 0);
                    spawn(ModRegistry.BLOOD_SMOKE.get(), p.x + (RND.nextDouble() - 0.5) * 1.5, p.y + (RND.nextDouble() - 0.5) * 1.5,
                            p.z + (RND.nextDouble() - 0.5) * 1.5, 0, 0.02, 0);
                }
                break;
            }
            case Kind.FIST: {
                double px = f.x + f.a * f.age, py = f.y + f.b * f.age, pz = f.z + f.c * f.age;
                if (RND.nextDouble() < q) spawn(ModRegistry.BLOOD_SPARK.get(), px, py, pz, 0, 0.02, 0);
                if (RND.nextDouble() < q * 0.4) spawn(ModRegistry.BLOOD_CUBE.get(), px, py, pz, 0, 0.02, 0);
                break;
            }
            case Kind.WAVE: {
                double sp = Math.hypot(f.a, f.b);
                if (sp < 1.0E-4) break;
                double dx = f.a / sp, dz = f.b / sp;
                double fx = f.x + f.a * f.age, fz = f.z + f.b * f.age;
                int n = (int) Math.ceil(4 * q);
                for (int i = 0; i < n; i++) {
                    double side = (RND.nextDouble() * 2 - 1) * f.c;
                    spawn(ModRegistry.BLOOD_SMOKE.get(), fx - dz * side, f.y + 0.5 + RND.nextDouble() * f.d, fz + dx * side, 0, 0.05, 0);
                }
                break;
            }
            case Kind.SLASH: {
                double yaw = Math.toRadians(f.a);
                double dx = Math.cos(yaw), dz = Math.sin(yaw);
                double along = f.b * easeOut(Mth.clamp(f.age / (float) f.life * 1.3f, 0f, 1f));
                double cx = f.x + dx * along, cz = f.z + dz * along;
                int n = (int) Math.ceil(5 * q);
                for (int i = 0; i < n; i++) {
                    double side = (RND.nextDouble() * 2 - 0.5) * f.c * 0.5;
                    spawn(ModRegistry.BLOOD_SPARK.get(), cx - dz * side, f.y + RND.nextDouble() * f.c * 0.5, cz + dx * side, 0, 0.02, 0);
                }
                break;
            }
            default:
                break;
        }
    }

    private static Vec3 meteorPos(Fx f, float pt) {
        float t = Mth.clamp((f.age + pt) / f.life, 0f, 1f);
        double height = f.a * (1.0 - t * t);
        double offset = (1.0 - t * t) * f.a * 0.25;
        return new Vec3(f.x + offset, f.y + height, f.z);
    }

    private static float easeOut(float t) {
        return 1f - (1f - t) * (1f - t);
    }

    // ================================================================
    //  screen shake / หน้าจอมืด / แฟลช
    // ================================================================
    public static float shakeAmount(Vec3 camPos, float pt) {
        if (SHAKES.isEmpty() || !KConfig.CLIENT.screenShake.get()) return 0f;
        float total = 0f;
        for (Shake s : SHAKES) {
            double dist = camPos.distanceTo(new Vec3(s.x, s.y, s.z));
            float falloff = (float) Math.max(0.0, 1.0 - dist / s.range); // ลดตามระยะ
            float fade = 1f - Mth.clamp((s.age + pt) / s.life, 0f, 1f);
            total += s.intensity * falloff * fade;
        }
        return Math.min(total, 4f) * KConfig.CLIENT.screenShakeScale.get().floatValue();
    }

    /** 0..1 ความมืดตอน Roar */
    public static float roarAlpha(float pt) {
        if (roarTicks <= 0) return 0f;
        float prog = 1f - (roarTicks - pt) / (float) roarMax;
        prog = Mth.clamp(prog, 0f, 1f);
        return prog < 0.15f ? prog / 0.15f : 1f - (prog - 0.15f) / 0.85f;
    }

    public static float flashAlpha(float pt) {
        if (flashTicks <= 0) return 0f;
        return Mth.clamp((flashTicks - pt) / (float) flashMax, 0f, 1f);
    }

    public static int flashColor() {
        return flashColor;
    }

    // ================================================================
    //  เรนเดอร์ quad
    // ================================================================
    public static void render(PoseStack ps, Camera cam, float pt) {
        if (FX.isEmpty()) return;
        Vec3 c = cam.getPosition();
        Matrix4f m = ps.last().pose();
        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        for (Fx f : FX) {
            renderFx(f, m, c, cam, pt);
        }
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static void emit(Matrix4f m, ResourceLocation tex, boolean additive, float[] p, float[] uv,
                             float r, float g, float b, float a) {
        if (a <= 0.003f) return;
        RenderSystem.setShaderTexture(0, tex);
        if (additive) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        } else {
            RenderSystem.defaultBlendFunc();
        }
        Tesselator ts = Tesselator.getInstance();
        BufferBuilder bb = ts.getBuilder();
        bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < 4; i++) {
            bb.vertex(m, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).uv(uv[i * 2], uv[i * 2 + 1]).color(r, g, b, a).endVertex();
        }
        ts.end();
    }

    /** quad แบนบนพื้น หมุนรอบแกน Y */
    private static void flat(Matrix4f m, Vec3 cam, ResourceLocation tex, boolean add, double x, double y, double z,
                             float half, float deg, float r, float g, float b, float a) {
        float rad = deg * Mth.DEG_TO_RAD;
        float cs = Mth.cos(rad), sn = Mth.sin(rad);
        float[] lx = {-1, 1, 1, -1};
        float[] lz = {-1, -1, 1, 1};
        float[] p = new float[12];
        for (int i = 0; i < 4; i++) {
            float ox = lx[i] * half, oz = lz[i] * half;
            p[i * 3] = (float) (x - cam.x) + ox * cs - oz * sn;
            p[i * 3 + 1] = (float) (y - cam.y);
            p[i * 3 + 2] = (float) (z - cam.z) + ox * sn + oz * cs;
        }
        emit(m, tex, add, p, STD_UV, r, g, b, a);
    }

    private static void billboard(Matrix4f m, Vec3 cam, Camera camera, ResourceLocation tex, boolean add,
                                  double x, double y, double z, float size, float r, float g, float b, float a) {
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();
        float cx = (float) (x - cam.x), cy = (float) (y - cam.y), cz = (float) (z - cam.z);
        float[] sx = {-1, 1, 1, -1};
        float[] sy = {-1, -1, 1, 1};
        float[] p = new float[12];
        for (int i = 0; i < 4; i++) {
            p[i * 3] = cx + (left.x * -sx[i] + up.x * sy[i]) * size;
            p[i * 3 + 1] = cy + (left.y * -sx[i] + up.y * sy[i]) * size;
            p[i * 3 + 2] = cz + (left.z * -sx[i] + up.z * sy[i]) * size;
        }
        emit(m, tex, add, p, STD_UV, r, g, b, a);
    }

    private static float fade(float t, int life, int in, int out) {
        float a = Math.min(1f, t / Math.max(1, in));
        float rem = life - t;
        if (rem < out) a *= Math.max(0f, rem / out);
        return a;
    }

    private static void renderFx(Fx f, Matrix4f m, Vec3 cam, Camera camera, float pt) {
        float t = f.age + pt;
        float pr = Mth.clamp(t / f.life, 0f, 1f);
        float r = ((f.color >> 16) & 255) / 255f;
        float g = ((f.color >> 8) & 255) / 255f;
        float b = (f.color & 255) / 255f;
        switch (f.kind) {
            case Kind.RUNE: {
                float a = fade(t, f.life, 5, Math.max(4, f.life / 5)) * (0.75f + 0.25f * Mth.sin(t * 0.4f));
                flat(m, cam, T_RUNE, true, f.x, f.y + 0.06, f.z, f.a, t * 4f, r, g, b, a);
                flat(m, cam, T_RUNE, true, f.x, f.y + 0.07, f.z, f.a * 0.62f, -t * 6f, 1f, 0.85f, 0.45f, a * 0.8f);
                break;
            }
            case Kind.RING: {
                float e = easeOut(pr);
                float a = (1f - pr) * (1f - pr) * 1.1f;
                flat(m, cam, T_RING, true, f.x, f.y + 0.12, f.z, Math.max(0.2f, f.a * e), 0f, r, g, b, a);
                flat(m, cam, T_RING, true, f.x, f.y + 0.4, f.z, Math.max(0.2f, f.a * e * 0.92f), 0f, 1f, 0.8f, 0.7f, a * 0.5f);
                break;
            }
            case Kind.LINE: {
                double len = Math.hypot(f.a, f.c);
                if (len < 1.0E-3) break;
                double dx = f.a / len, dz = f.c / len;
                float hw = f.d * 0.5f;
                double px = -dz * hw, pz = dx * hw;
                float y0 = (float) (f.y - cam.y) + 0.1f;
                float y1 = y0 + f.b;
                float x0 = (float) (f.x - cam.x), z0 = (float) (f.z - cam.z);
                float x1 = x0 + f.a, z1 = z0 + f.c;
                float[] p = {
                        (float) (x0 - px), y0, (float) (z0 - pz),
                        (float) (x0 + px), y0, (float) (z0 + pz),
                        (float) (x1 + px), y1, (float) (z1 + pz),
                        (float) (x1 - px), y1, (float) (z1 - pz)};
                float scroll = t * 0.12f;
                float v1 = (float) (len / 8.0);
                float[] uv = {0, -scroll, 1, -scroll, 1, v1 - scroll, 0, v1 - scroll};
                float a = fade(t, f.life, 4, 6) * (0.55f + 0.25f * Mth.sin(t * 0.5f));
                emit(m, T_LINE, true, p, uv, r, g, b, a);
                break;
            }
            case Kind.SLASH: {
                double yaw = Math.toRadians(f.a);
                double dx = Math.cos(yaw), dz = Math.sin(yaw);
                double px = -dz, pz = dx;
                float tilt = 0.35f;
                float ct = Mth.cos(tilt), st = Mth.sin(tilt);
                float w = f.c, h = f.c * 0.6f;
                for (int layer = 0; layer < 3; layer++) {
                    float lagged = Mth.clamp(pr * 1.3f - layer * 0.07f, 0f, 1f);
                    double along = f.b * easeOut(lagged);
                    double cx = f.x + dx * along - cam.x;
                    double cy = f.y + h * 0.55 + 0.5 - cam.y;
                    double cz = f.z + dz * along - cam.z;
                    float ux = (float) (px * ct), uy = st, uz = (float) (pz * ct);
                    float vx = (float) (-px * st), vy = ct, vz = (float) (-pz * st);
                    float hw = w * 0.5f, hh = h * 0.5f;
                    float[] p = new float[12];
                    float[] sx = {-1, 1, 1, -1};
                    float[] sy = {-1, -1, 1, 1};
                    for (int i = 0; i < 4; i++) {
                        p[i * 3] = (float) cx + ux * sx[i] * hw + vx * sy[i] * hh;
                        p[i * 3 + 1] = (float) cy + uy * sx[i] * hw + vy * sy[i] * hh;
                        p[i * 3 + 2] = (float) cz + uz * sx[i] * hw + vz * sy[i] * hh;
                    }
                    float a = (float) Math.pow(Math.sin(Math.min(1f, pr * 1.05f) * Math.PI), 0.7) * (1f - layer * 0.3f);
                    emit(m, T_SLASH, true, p, new float[]{0, 1, 1, 1, 1, 0, 0, 0}, r, g, b, a);
                    if (layer == 0) {
                        // แกนสว่างสีขาวชมพู
                        for (int i = 0; i < 4; i++) {
                            p[i * 3] = (float) cx + ux * sx[i] * hw * 0.8f + vx * sy[i] * hh * 0.6f;
                            p[i * 3 + 1] = (float) cy + uy * sx[i] * hw * 0.8f + vy * sy[i] * hh * 0.6f;
                            p[i * 3 + 2] = (float) cz + uz * sx[i] * hw * 0.8f + vz * sy[i] * hh * 0.6f;
                        }
                        emit(m, T_SLASH, true, p, new float[]{0, 1, 1, 1, 1, 0, 0, 0}, 1f, 0.82f, 0.82f, a * 0.9f);
                    }
                }
                break;
            }
            case Kind.SPIKE: {
                float rise;
                if (pr < 0.2f) {
                    float k = pr / 0.2f;
                    rise = 1f - (1f - k) * (1f - k) * (1f - k);
                } else if (pr > 0.75f) {
                    rise = 1f - (pr - 0.75f) / 0.25f;
                } else {
                    rise = 1f;
                }
                float hh = f.a * rise;
                float w = f.b * 1.5f;
                for (int k = 0; k < 2; k++) {
                    double ang = f.seed * Math.PI + k * Math.PI / 2;
                    float dx = (float) Math.cos(ang) * w * 0.5f, dz = (float) Math.sin(ang) * w * 0.5f;
                    float cx = (float) (f.x - cam.x), cy = (float) (f.y - cam.y), cz = (float) (f.z - cam.z);
                    float tw = 0.08f;
                    float[] p = {
                            cx - dx, cy, cz - dz,
                            cx + dx, cy, cz + dz,
                            cx + dx * tw, cy + hh, cz + dz * tw,
                            cx - dx * tw, cy + hh, cz - dz * tw};
                    emit(m, T_SPIKE, true, p, new float[]{0, 1, 1, 1, 1, 0, 0, 0}, r, g, b, 0.95f);
                }
                flat(m, cam, T_SPLAT, false, f.x, f.y + 0.05, f.z, f.b * 1.2f, f.seed * 360f, 0.7f, 0.05f, 0.1f, 0.8f * (1f - pr));
                break;
            }
            case Kind.METEOR: {
                Vec3 p = meteorPos(f, pt);
                float s = f.b * 0.9f;
                billboard(m, cam, camera, T_METEOR, true, p.x, p.y, p.z, s * 1.9f, r, g * 0.6f, b * 0.6f, 0.55f);
                billboard(m, cam, camera, T_METEOR, true, p.x, p.y, p.z, s, 1f, 0.55f, 0.35f, 1f);
                billboard(m, cam, camera, T_METEOR, true, p.x, p.y, p.z, s * 0.5f, 1f, 0.95f, 0.85f, 1f);
                break;
            }
            case Kind.WAVE: {
                double sp = Math.hypot(f.a, f.b);
                if (sp < 1.0E-4) break;
                double dx = f.a / sp, dz = f.b / sp;
                double px = -dz, pz = dx;
                double fx = f.x + f.a * t, fz = f.z + f.b * t;
                float hw = f.c;
                float scroll = t * 0.08f;
                for (int layer = 0; layer < 3; layer++) {
                    double cx = fx - dx * layer * 1.4 - cam.x;
                    double cz = fz - dz * layer * 1.4 - cam.z;
                    float y0 = (float) (f.y - cam.y);
                    float h = f.d * (1f - layer * 0.12f) + Mth.sin(t * 0.3f + layer) * 0.2f;
                    float[] p = {
                            (float) (cx - px * hw), y0, (float) (cz - pz * hw),
                            (float) (cx + px * hw), y0, (float) (cz + pz * hw),
                            (float) (cx + px * hw), y0 + h, (float) (cz + pz * hw),
                            (float) (cx - px * hw), y0 + h, (float) (cz - pz * hw)};
                    float u1 = hw / 3f;
                    float[] uv = {scroll, 1, u1 + scroll, 1, u1 + scroll, 0, scroll, 0};
                    float a = fade(t, f.life, 4, 10) * (1f - layer * 0.28f);
                    emit(m, T_WAVE, true, p, uv, r, g, b, a);
                }
                break;
            }
            case Kind.DECAL: {
                if ((int) f.b == 1) { // ทะเลเลือด
                    float half = f.a * Math.min(1f, t / 30f);
                    float a = fade(t, f.life, 12, 20) * 0.8f;
                    flat(m, cam, T_SEA, false, f.x, f.y + 0.04, f.z, Math.max(0.1f, half), t * 0.6f, 0.9f, 0.9f, 0.9f, a);
                    flat(m, cam, T_SEA, true, f.x, f.y + 0.06, f.z, Math.max(0.1f, half * 0.95f), -t * 0.9f, 0.5f, 0.12f, 0.15f, a * 0.45f);
                } else { // รอยเลือด
                    float a = fade(t, f.life, 3, Math.max(6, f.life / 3)) * 0.85f;
                    flat(m, cam, T_SPLAT, false, f.x, f.y + 0.045, f.z, f.a, f.seed * 360f, 0.8f, 0.8f, 0.8f, a);
                }
                break;
            }
            case Kind.FIST: {
                double px = f.x + f.a * t, py = f.y + f.b * t, pz = f.z + f.c * t;
                billboard(m, cam, camera, T_METEOR, true, px, py, pz, 1.7f, r, g * 0.5f, b * 0.5f, 0.6f);
                billboard(m, cam, camera, T_METEOR, true, px, py, pz, 0.95f, 1f, 0.7f, 0.6f, 1f);
                break;
            }
            default:
                break;
        }
    }
}
