package com.kesshura.client.particle;

import com.kesshura.config.KConfig;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/**
 * Particle เลือดกำหนดเอง (texture เองทั้งหมด ไม่ใช่ของ vanilla)
 *  mode 0 = ประกายแดง (เรืองแสง additive)
 *  mode 1 = ลูกบาศก์เลือดลอย (เรืองแสง additive หมุนได้)
 *  mode 2 = ควันเลือด (ทึบกึ่งโปร่ง ขยายตัว)
 * - fullbright ผ่าน getLightColor
 * - นับจำนวนที่มีอยู่และ Provider ปฏิเสธการสร้างเมื่อเกิน particleCap ใน config
 */
public class BloodParticle extends TextureSheetParticle {
    /** จำนวน particle ของม็อดที่ยังอยู่ (ประมาณ) */
    public static int live = 0;

    /** render type แบบ additive blending: ผสมสีสว่างเรืองแสง */
    public static final ParticleRenderType ADDITIVE = new ParticleRenderType() {
        @Override
        public void begin(BufferBuilder builder, TextureManager textures) {
            RenderSystem.depthMask(false);
            RenderSystem.setShader(GameRenderer::getParticleShader);
            RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        }

        @Override
        public void end(Tesselator tesselator) {
            tesselator.end();
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(true);
        }

        @Override
        public String toString() {
            return "kesshura:additive";
        }
    };

    private final int mode;
    private final float spin;
    private final float baseSize;
    private boolean counted = true;

    protected BloodParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz,
                            SpriteSet sprites, int mode) {
        super(level, x, y, z);
        this.mode = mode;
        live++;
        this.xd = vx + (random.nextDouble() - 0.5) * 0.02;
        this.yd = vy + (random.nextDouble() - 0.5) * 0.02;
        this.zd = vz + (random.nextDouble() - 0.5) * 0.02;
        this.pickSprite(sprites);
        this.hasPhysics = false;
        switch (mode) {
            case 0: // ประกาย
                this.lifetime = 12 + random.nextInt(14);
                this.baseSize = 0.18f + random.nextFloat() * 0.18f;
                this.gravity = 0.0f;
                this.friction = 0.9f;
                this.rCol = 1.0f;
                this.gCol = 0.25f + random.nextFloat() * 0.2f;
                this.bCol = 0.25f;
                this.spin = 0f;
                break;
            case 1: // ลูกบาศก์เลือด
                this.lifetime = 24 + random.nextInt(24);
                this.baseSize = 0.22f + random.nextFloat() * 0.22f;
                this.gravity = 0.04f;
                this.friction = 0.96f;
                this.rCol = 1.0f;
                this.gCol = 0.1f + random.nextFloat() * 0.15f;
                this.bCol = 0.12f;
                this.spin = (random.nextFloat() - 0.5f) * 0.4f;
                this.roll = random.nextFloat() * 6.28f;
                this.oRoll = this.roll;
                break;
            default: // ควัน
                this.lifetime = 30 + random.nextInt(25);
                this.baseSize = 0.5f + random.nextFloat() * 0.6f;
                this.gravity = -0.01f;
                this.friction = 0.94f;
                this.rCol = 0.55f;
                this.gCol = 0.04f;
                this.bCol = 0.07f;
                this.spin = (random.nextFloat() - 0.5f) * 0.1f;
                break;
        }
        this.quadSize = baseSize;
    }

    @Override
    public void tick() {
        super.tick();
        this.oRoll = this.roll;
        this.roll += spin;
        float p = (float) this.age / (float) this.lifetime;
        if (mode == 2) {
            this.alpha = Mth.clamp((1.0f - p) * 0.75f, 0f, 1f);
            this.quadSize = baseSize * (1.0f + p * 1.6f);
        } else {
            this.alpha = Mth.clamp(1.0f - p * p, 0f, 1f);
            this.quadSize = baseSize * (1.0f - p * 0.5f);
        }
    }

    @Override
    public float getQuadSize(float partialTick) {
        return this.quadSize;
    }

    /** fullbright: ไม่ขึ้นกับแสงรอบตัว */
    @Override
    public int getLightColor(float partialTick) {
        return 15728880;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return mode == 2 ? ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT : ADDITIVE;
    }

    @Override
    public void remove() {
        super.remove();
        if (counted) {
            counted = false;
            if (live > 0) live--;
        }
    }

    /** Provider ของ particle ทั้ง 3 ชนิด (ผูกกับ SpriteSet ใน particles/*.json) */
    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        private final int mode;

        public Provider(SpriteSet sprites, int mode) {
            this.sprites = sprites;
            this.mode = mode;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz) {
            if (live >= KConfig.CLIENT.particleCap.get()) return null; // เพดานจำนวน particle
            return new BloodParticle(level, x, y, z, vx, vy, vz, sprites, mode);
        }
    }
}
