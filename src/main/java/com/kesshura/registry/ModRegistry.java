package com.kesshura.registry;

import com.kesshura.KesshuraMod;
import com.kesshura.entity.BloodArmEntity;
import com.kesshura.entity.KesshuraEntity;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** ลงทะเบียนเอนทิตี ไอเท็ม particle และเสียงทั้งหมดของม็อด */
public final class ModRegistry {
    private ModRegistry() {}

    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, KesshuraMod.MOD_ID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, KesshuraMod.MOD_ID);
    public static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, KesshuraMod.MOD_ID);
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, KesshuraMod.MOD_ID);

    /** แท็กบล็อกที่บอสห้ามทำลาย (data/kesshura/tags/blocks/boss_unbreakable.json) */
    public static final TagKey<Block> BOSS_UNBREAKABLE =
            BlockTags.create(new ResourceLocation(KesshuraMod.MOD_ID, "boss_unbreakable"));

    // ---------- เอนทิตี ----------
    /** hitbox 6x12, tracking range 128 (>= 64), fireImmune (noCulling ตั้งใน constructor ของเอนทิตี) */
    public static final RegistryObject<EntityType<KesshuraEntity>> KESSHURA = ENTITIES.register("kesshura",
            () -> EntityType.Builder.<KesshuraEntity>of(KesshuraEntity::new, MobCategory.MONSTER)
                    .sized(6.0F, 12.0F)
                    .clientTrackingRange(128)
                    .updateInterval(2)
                    .fireImmune()
                    .build("kesshura"));

    public static final RegistryObject<EntityType<BloodArmEntity>> BLOOD_ARM = ENTITIES.register("blood_arm",
            () -> EntityType.Builder.<BloodArmEntity>of(BloodArmEntity::new, MobCategory.MONSTER)
                    .sized(2.4F, 4.5F)
                    .clientTrackingRange(96)
                    .updateInterval(2)
                    .fireImmune()
                    .build("blood_arm"));

    // ---------- ไอเท็ม ----------
    public static final RegistryObject<Item> KESSHURA_SPAWN_EGG = ITEMS.register("kesshura_spawn_egg",
            () -> new ForgeSpawnEggItem(KESSHURA, 0xE8E8EE, 0xB01020, new Item.Properties()));
    /** ลูกปัดสวดมนต์โลหิต: ไอเท็มดรอปของบอส */
    public static final RegistryObject<Item> BLOOD_BEAD = ITEMS.register("blood_bead",
            () -> new Item(new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC).fireResistant()));

    // ---------- Particle ----------
    public static final RegistryObject<SimpleParticleType> BLOOD_SPARK =
            PARTICLES.register("blood_spark", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> BLOOD_CUBE =
            PARTICLES.register("blood_cube", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> BLOOD_SMOKE =
            PARTICLES.register("blood_smoke", () -> new SimpleParticleType(false));

    // ---------- เสียง (ผูกกับเสียง vanilla ผ่าน sounds.json) ----------
    public static final RegistryObject<SoundEvent> SND_ROAR = sound("kesshura.roar");
    public static final RegistryObject<SoundEvent> SND_SLAM = sound("kesshura.slam");
    public static final RegistryObject<SoundEvent> SND_SLASH = sound("kesshura.slash");
    public static final RegistryObject<SoundEvent> SND_METEOR = sound("kesshura.meteor");
    public static final RegistryObject<SoundEvent> SND_REBIRTH = sound("kesshura.rebirth");
    public static final RegistryObject<SoundEvent> SND_VEIL_BREAK = sound("kesshura.veil_break");
    public static final RegistryObject<SoundEvent> SND_HURT = sound("kesshura.hurt");
    public static final RegistryObject<SoundEvent> SND_DEATH = sound("kesshura.death");
    public static final RegistryObject<SoundEvent> SND_AMBIENT = sound("kesshura.ambient");
    public static final RegistryObject<SoundEvent> SND_WHOOSH = sound("kesshura.whoosh");
    public static final RegistryObject<SoundEvent> SND_TSUNAMI = sound("kesshura.tsunami");
    public static final RegistryObject<SoundEvent> SND_DOMAIN = sound("kesshura.domain");
    public static final RegistryObject<SoundEvent> SND_SPIKE = sound("kesshura.spike");
    public static final RegistryObject<SoundEvent> SND_TELEGRAPH = sound("kesshura.telegraph");
    public static final RegistryObject<SoundEvent> SND_GRASP = sound("kesshura.grasp");

    private static RegistryObject<SoundEvent> sound(String name) {
        return SOUNDS.register(name,
                () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(KesshuraMod.MOD_ID, name)));
    }

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        ITEMS.register(bus);
        PARTICLES.register(bus);
        SOUNDS.register(bus);
    }
}
