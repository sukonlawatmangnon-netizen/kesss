package com.kesshura.client;

import com.kesshura.KesshuraMod;
import com.kesshura.config.KConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** event ฝั่งไคลเอนต์ (forge bus): วาดเอฟเฟกต์, screen shake, ฟ้าแดงตอน Domain, ซ่อน boss bar vanilla */
@Mod.EventBusSubscriber(modid = KesshuraMod.MOD_ID, value = Dist.CLIENT)
public final class ClientForgeEvents {
    private ClientForgeEvents() {}

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent e) {
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            ClientVfx.render(e.getPoseStack(), e.getCamera(), e.getPartialTick());
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientBoss.tick(mc);
        if (!mc.isPaused()) ClientVfx.tick();
    }

    /** หน้าจอสั่น ลดตามระยะ (คำนวณใน ClientVfx.shakeAmount) */
    @SubscribeEvent
    public static void onCamera(ViewportEvent.ComputeCameraAngles e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float pt = (float) e.getPartialTick();
        float amt = ClientVfx.shakeAmount(e.getCamera().getPosition(), pt);
        if (amt <= 0.001f) return;
        float time = mc.level.getGameTime() + pt;
        e.setYaw(e.getYaw() + Mth.sin(time * 1.9f) * amt * 1.4f);
        e.setPitch(e.getPitch() + Mth.cos(time * 2.4f) * amt * 1.4f);
        e.setRoll(e.getRoll() + Mth.sin(time * 3.3f) * amt * 1.0f);
    }

    /** ท้องฟ้า/หมอกแดงตอน Crimson Domain */
    @SubscribeEvent
    public static void onFogColor(ViewportEvent.ComputeFogColor e) {
        float f = ClientBoss.domainFade((float) e.getPartialTick());
        if (f <= 0.001f) return;
        e.setRed(Mth.lerp(f, e.getRed(), 0.62f));
        e.setGreen(Mth.lerp(f, e.getGreen(), 0.03f));
        e.setBlue(Mth.lerp(f, e.getBlue(), 0.05f));
    }

    @SubscribeEvent
    public static void onFog(ViewportEvent.RenderFog e) {
        float f = ClientBoss.domainFade((float) e.getPartialTick());
        if (f <= 0.001f) return;
        e.setNearPlaneDistance(Mth.lerp(f, e.getNearPlaneDistance(), 0f));
        e.setFarPlaneDistance(Mth.lerp(f, e.getFarPlaneDistance(), 110f));
        e.setCanceled(true);
    }

    /** ซ่อน boss bar ของ vanilla เมื่อใช้หลอดเลือดกำหนดเองอยู่ */
    @SubscribeEvent
    public static void onOverlayPre(RenderGuiOverlayEvent.Pre e) {
        if (e.getOverlay() == VanillaGuiOverlay.BOSS_EVENT_PROGRESS.type()
                && ClientBoss.current != null && KConfig.CLIENT.bossBar.get()) {
            e.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        ClientVfx.clear();
        ClientBoss.current = null;
    }
}
