package com.kesshura.client;

import com.kesshura.KesshuraMod;
import com.kesshura.entity.BloodArmEntity;
import com.kesshura.entity.KesshuraEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * โมเดลและ renderer ของ GeckoLib (ไฟล์ geo/animation/texture สร้างโดย tools/AssetGenerator.java)
 * - ตาและลายเลือดเรืองแสงด้วย AutoGlowingGeoLayer (อ่าน texture ชื่อ *_glowmask.png)
 * - phase 3 ขึ้นไปใช้ texture "awakened" ที่ตาเรืองแรงขึ้นและเส้นเลือดสว่างขึ้น
 */
public final class GeoClient {
    private GeoClient() {}

    private static ResourceLocation rl(String path) {
        return new ResourceLocation(KesshuraMod.MOD_ID, path);
    }

    public static class KesshuraModel extends GeoModel<KesshuraEntity> {
        private static final ResourceLocation MODEL = rl("geo/kesshura.geo.json");
        private static final ResourceLocation ANIM = rl("animations/kesshura.animation.json");
        private static final ResourceLocation TEX = rl("textures/entity/kesshura.png");
        private static final ResourceLocation TEX_AWAKENED = rl("textures/entity/kesshura_awakened.png");

        @Override
        public ResourceLocation getModelResource(KesshuraEntity animatable) {
            return MODEL;
        }

        @Override
        public ResourceLocation getTextureResource(KesshuraEntity animatable) {
            return animatable.syncedPhase() >= 3 ? TEX_AWAKENED : TEX;
        }

        @Override
        public ResourceLocation getAnimationResource(KesshuraEntity animatable) {
            return ANIM;
        }
    }

    public static class KesshuraRenderer extends GeoEntityRenderer<KesshuraEntity> {
        public KesshuraRenderer(EntityRendererProvider.Context context) {
            super(context, new KesshuraModel());
            addRenderLayer(new AutoGlowingGeoLayer<>(this));
            this.shadowRadius = 5.0F;
        }

        /** ตายแล้วไม่ล้มตะแคงแบบ vanilla (ใช้อนิเมชัน death แทน) */
        protected float getDeathMaxRotation(KesshuraEntity animatable) {
            return 0.0F;
        }
    }

    public static class BloodArmModel extends GeoModel<BloodArmEntity> {
        private static final ResourceLocation ARM_MODEL = rl("geo/blood_arm.geo.json");
        private static final ResourceLocation ARM_ANIM = rl("animations/blood_arm.animation.json");
        private static final ResourceLocation ARM_TEX = rl("textures/entity/blood_arm.png");
        private static final ResourceLocation PILLAR_MODEL = rl("geo/blood_pillar.geo.json");
        private static final ResourceLocation PILLAR_ANIM = rl("animations/blood_pillar.animation.json");
        private static final ResourceLocation PILLAR_TEX = rl("textures/entity/blood_pillar.png");

        @Override
        public ResourceLocation getModelResource(BloodArmEntity a) {
            return a.getMode() == BloodArmEntity.MODE_PILLAR ? PILLAR_MODEL : ARM_MODEL;
        }

        @Override
        public ResourceLocation getTextureResource(BloodArmEntity a) {
            return a.getMode() == BloodArmEntity.MODE_PILLAR ? PILLAR_TEX : ARM_TEX;
        }

        @Override
        public ResourceLocation getAnimationResource(BloodArmEntity a) {
            return a.getMode() == BloodArmEntity.MODE_PILLAR ? PILLAR_ANIM : ARM_ANIM;
        }
    }

    public static class BloodArmRenderer extends GeoEntityRenderer<BloodArmEntity> {
        public BloodArmRenderer(EntityRendererProvider.Context context) {
            super(context, new BloodArmModel());
            addRenderLayer(new AutoGlowingGeoLayer<>(this));
            this.shadowRadius = 1.5F;
        }
    }
}
