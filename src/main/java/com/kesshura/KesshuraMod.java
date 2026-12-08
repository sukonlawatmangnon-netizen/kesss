package com.kesshura;

import com.kesshura.config.KConfig;
import com.kesshura.entity.BloodArmEntity;
import com.kesshura.entity.KesshuraEntity;
import com.kesshura.net.KNet;
import com.kesshura.registry.ModRegistry;
import com.mojang.logging.LogUtils;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * คลาสหลักของม็อด Kesshura: Sovereign of Blood (mod id: kesshura)
 * โค้ดฝั่งไคลเอนต์ทั้งหมดอยู่ใน package com.kesshura.client และลงทะเบียนผ่าน
 * @Mod.EventBusSubscriber(value = Dist.CLIENT) เท่านั้น เพื่อไม่ให้ dedicated server โหลดคลาสไคลเอนต์
 */
@Mod(KesshuraMod.MOD_ID)
public class KesshuraMod {
    public static final String MOD_ID = "kesshura";
    public static final Logger LOGGER = LogUtils.getLogger();

    public KesshuraMod() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ModRegistry.register(bus);
        KConfig.register();
        bus.addListener(this::commonSetup);
        bus.addListener(this::registerAttributes);
        bus.addListener(this::buildTabs);
    }

    private void commonSetup(FMLCommonSetupEvent e) {
        e.enqueueWork(KNet::register);
    }

    private void registerAttributes(EntityAttributeCreationEvent e) {
        e.put(ModRegistry.KESSHURA.get(), KesshuraEntity.attributes().build());
        e.put(ModRegistry.BLOOD_ARM.get(), BloodArmEntity.attributes().build());
    }

    private void buildTabs(BuildCreativeModeTabContentsEvent e) {
        if (e.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
            e.accept(ModRegistry.KESSHURA_SPAWN_EGG);
        }
        if (e.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            e.accept(ModRegistry.BLOOD_BEAD);
        }
    }
}
