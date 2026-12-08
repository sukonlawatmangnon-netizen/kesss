package com.kesshura.client;

import com.kesshura.KesshuraMod;
import com.kesshura.client.particle.BloodParticle;
import com.kesshura.registry.ModRegistry;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * ลงทะเบียนฝั่งไคลเอนต์ (mod event bus) ใช้ value = Dist.CLIENT
 * จึงไม่ถูกโหลดบน dedicated server
 */
@Mod.EventBusSubscriber(modid = KesshuraMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup() {}

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(ModRegistry.KESSHURA.get(), GeoClient.KesshuraRenderer::new);
        e.registerEntityRenderer(ModRegistry.BLOOD_ARM.get(), GeoClient.BloodArmRenderer::new);
    }

    @SubscribeEvent
    public static void registerParticles(RegisterParticleProvidersEvent e) {
        e.registerSpriteSet(ModRegistry.BLOOD_SPARK.get(), s -> new BloodParticle.Provider(s, 0));
        e.registerSpriteSet(ModRegistry.BLOOD_CUBE.get(), s -> new BloodParticle.Provider(s, 1));
        e.registerSpriteSet(ModRegistry.BLOOD_SMOKE.get(), s -> new BloodParticle.Provider(s, 2));
    }

    @SubscribeEvent
    public static void registerOverlays(RegisterGuiOverlaysEvent e) {
        e.registerAboveAll("kesshura_vignette", BossHud::renderVignette);
        e.registerAboveAll("kesshura_boss_bar", BossHud::renderBar);
    }
}
