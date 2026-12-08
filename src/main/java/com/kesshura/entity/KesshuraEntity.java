package com.kesshura.entity;

import com.kesshura.block.BlockBreakQueue;
import com.kesshura.config.KConfig;
import com.kesshura.registry.ModRegistry;
import com.kesshura.vfx.BossVfx;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Kesshura: Sovereign of Blood (ราชาอสุระโลหิต)
 *
 * ภาพรวมระบบ:
 *  - custom health pool (double ฝั่งเซิร์ฟเวอร์) ค่าเริ่มต้น 500,000 ซิงก์ไปไคลเอนต์ด้วย FLOAT
 *    และสเกล vanilla health (max 1024) ตามสัดส่วนเพื่อให้ม็อดอื่นที่อ่านเลือดเห็นค่าสมเหตุสมผล
 *  - จุดตัดสินดาเมจหลัก = hurt()/actuallyHurt() (ไม่เรียก super จึงไม่มี invulnerableTime/คูลดาวน์ i-frame)
 *    ลำดับ: Damage Cap -> Bloodlust Adaptation -> Blood Veil -> ลด custom health
 *  - setHealth() จากภายนอกถูกบล็อก (เขียนผ่านเมธอดภายในเท่านั้น)
 *  - ไม่ใช้ pathfinding: noPhysics + เกาะพื้นด้วยการสแกนบล็อกเอง จึงไม่ติดภูมิประเทศและใช้ใน arena ได้
 */
public class KesshuraEntity extends Mob implements GeoEntity, Enemy {

    // ---------- ค่าที่ซิงก์ไปไคลเอนต์ ----------
    private static final EntityDataAccessor<Float> D_HP = SynchedEntityData.defineId(KesshuraEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> D_MAX = SynchedEntityData.defineId(KesshuraEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> D_VEIL = SynchedEntityData.defineId(KesshuraEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> D_VEIL_MAX = SynchedEntityData.defineId(KesshuraEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> D_PHASE = SynchedEntityData.defineId(KesshuraEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> D_FLAGS = SynchedEntityData.defineId(KesshuraEntity.class, EntityDataSerializers.INT);

    public static final int FLAG_ENRAGED = 1;
    public static final int FLAG_REBIRTH = 2;
    public static final int FLAG_DOMAIN = 4;
    public static final int FLAG_STUNNED = 8;

    /** เกณฑ์ Blood Rebirth: 75/50/25/10% */
    public static final double[] REBIRTH_THRESHOLDS = {0.75, 0.50, 0.25, 0.10};
    private static final int DEATH_TICKS = 90;
    private static final int XP_REWARD = 2500;
    private static final int PENDING_SPIKE = 0;
    private static final int PENDING_METEOR = 1;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    // ---------- สถานะเลือด (ฝั่งเซิร์ฟเวอร์เป็นต้นฉบับ) ----------
    private boolean ready;
    private boolean internalHealth;
    private boolean dying;
    private double hp;
    private double maxHp;
    private double veil;
    private double veilMax;
    private int rebirthMask;
    private int phase = 1;
    private int rebirthTicks;
    private int adaptStacks;
    private long lastHitTick = -100000L;
    private int fightTicks;
    private int absentTicks;
    private int stunTicks;
    private long lastHurtFx = -100L;

    // ---------- สถานะ AI/สกิล ----------
    private ServerPlayer target;
    private Skill current = Skill.NONE;
    private Skill lastSkill = Skill.NONE;
    private double clock;
    private int tNow;
    private int tPrev;
    private int skillTotal;
    private int skillParam;
    private Vec3 skillDir = new Vec3(0, 0, 1);
    private final Vec3[] skillPoints = new Vec3[4];
    private final Vec3[] slashDirs = new Vec3[3];
    private int idleTicks = 60;
    private final int[] cooldowns = new int[Skill.values().length];
    private final Set<UUID> rushHit = new HashSet<>();
    private final List<Pending> pending = new ArrayList<>();
    private final List<Zone> zones = new ArrayList<>();
    private final List<Wave> waves = new ArrayList<>();
    private final List<Fist> fists = new ArrayList<>();
    private final List<UUID> pillarIds = new ArrayList<>();
    private int domainEndTick;

    private record Pending(int kind, long due, Vec3 pos, float radius, float damage) {}

    private static final class Zone {
        final Vec3 center;
        final long start;
        final int duration;
        final double radius;

        Zone(Vec3 c, long s, int d, double r) {
            center = c;
            start = s;
            duration = d;
            radius = r;
        }
    }

    private static final class Wave {
        final Vec3 start;
        final Vec3 dir;
        final double speed;
        final double halfWidth;
        final double height;
        final double baseY;
        final long born;
        final int life;
        final Set<UUID> hit = new HashSet<>();

        Wave(Vec3 s, Vec3 d, double sp, double hw, double h, double by, long b, int l) {
            start = s;
            dir = d;
            speed = sp;
            halfWidth = hw;
            height = h;
            baseY = by;
            born = b;
            life = l;
        }
    }

    private static final class Fist {
        Vec3 pos;
        final Vec3 vel;
        int life;

        Fist(Vec3 p, Vec3 v, int l) {
            pos = p;
            vel = v;
            life = l;
        }
    }

    // ================================================================
    //  สร้างเอนทิตี / attributes
    // ================================================================
    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 1024.0)               // เพดาน vanilla
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 96.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)         // กันน็อกแบ็ก 100%
                .add(Attributes.ATTACK_DAMAGE, 20.0);
    }

    public KesshuraEntity(EntityType<? extends KesshuraEntity> type, Level level) {
        super(type, level);
        this.noCulling = true;        // ไม่ถูกตัดการเรนเดอร์เมื่อมุมกล้องไม่เห็นตัวหลัก
        this.noPhysics = true;        // ไม่ชนภูมิประเทศ (ไม่ใช้ pathfinding)
        this.setNoGravity(true);
        this.setPersistenceRequired();
        initStats();
        this.ready = true;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(D_HP, 1.0F);
        this.entityData.define(D_MAX, 1.0F);
        this.entityData.define(D_VEIL, 0.0F);
        this.entityData.define(D_VEIL_MAX, 1.0F);
        this.entityData.define(D_PHASE, 1);
        this.entityData.define(D_FLAGS, 0);
    }

    private void initStats() {
        maxHp = KConfig.COMMON.maxHealth.get();
        hp = maxHp;
        veilMax = maxHp * KConfig.COMMON.veilPercent.get() / 100.0;
        veil = veilMax;
        phase = 1;
        syncAll();
    }

    // ================================================================
    //  getter สำหรับ UI / GameTest
    // ================================================================
    public double getCustomHealth() { return hp; }
    public double getCustomMaxHealth() { return maxHp; }
    public double getVeil() { return veil; }
    public double getVeilMax() { return veilMax; }
    public int getPhase() { return phase; }
    public int getRebirthMask() { return rebirthMask; }
    public int getAdaptStacks() { return adaptStacks; }
    public boolean isRebirthInvulnerable() { return rebirthTicks > 0; }
    public boolean isDeathAllowed() { return dying || hp <= 0; }
    public Skill getCurrentSkill() { return current; }

    /** ค่าที่ไคลเอนต์อ่านได้ (ซิงก์ผ่าน SynchedEntityData) */
    public float syncedHp() { return this.entityData.get(D_HP); }
    public float syncedMax() { return this.entityData.get(D_MAX); }
    public float syncedVeil() { return this.entityData.get(D_VEIL); }
    public float syncedVeilMax() { return this.entityData.get(D_VEIL_MAX); }
    public int syncedPhase() { return this.entityData.get(D_PHASE); }
    public int syncedFlags() { return this.entityData.get(D_FLAGS); }
    public boolean hasFlag(int f) { return (syncedFlags() & f) != 0; }
    public boolean isEnraged() { return hasFlag(FLAG_ENRAGED); }

    public double damageCap() {
        return maxHp * KConfig.COMMON.damageCapPercent.get() / 100.0;
    }

    public int maxAdaptStacks() {
        return (int) Math.ceil(KConfig.COMMON.adaptMaxResistance.get() / KConfig.COMMON.adaptPerStack.get());
    }

    public double currentResistance() {
        return Math.min(KConfig.COMMON.adaptMaxResistance.get(), adaptStacks * KConfig.COMMON.adaptPerStack.get());
    }

    /** สำหรับ GameTest: ตั้งเลือด custom ตรงๆ (ไม่ผ่านระบบดาเมจ) */
    public void debugSetHealth(double value) {
        hp = Mth.clamp(value, 1.0, maxHp);
        syncAll();
    }

    public void debugSetVeil(double value) {
        veil = Mth.clamp(value, 0.0, veilMax);
        syncAll();
    }

    public void debugEndRebirth() {
        rebirthTicks = 0;
        setFlag(FLAG_REBIRTH, false);
    }

    // ================================================================
    //  ซิงก์เลือด
    // ================================================================
    private void syncAll() {
        this.entityData.set(D_HP, (float) hp);
        this.entityData.set(D_MAX, (float) maxHp);
        this.entityData.set(D_VEIL, (float) veil);
        this.entityData.set(D_VEIL_MAX, (float) veilMax);
        this.entityData.set(D_PHASE, phase);
        syncVanillaHealth();
    }

    /** สเกล vanilla health ตามสัดส่วนของ custom pool */
    private void syncVanillaHealth() {
        float scaled;
        if (hp <= 0) {
            scaled = 0f;
        } else {
            scaled = (float) Math.max(1.0, hp / maxHp * this.getMaxHealth());
        }
        internalHealth = true;
        try {
            super.setHealth(scaled);
        } finally {
            internalHealth = false;
        }
    }

    private void setFlag(int flag, boolean on) {
        int f = this.entityData.get(D_FLAGS);
        int n = on ? (f | flag) : (f & ~flag);
        if (n != f) this.entityData.set(D_FLAGS, n);
    }

    /**
     * บล็อก setHealth() จากภายนอก (ม็อดอื่น/คำสั่ง): ไม่ทำให้ custom health ลดหรือเพิ่ม
     * ยกเว้น config allowExternalSetHealthKill และค่า <= 0
     * หมายเหตุ: ถูกเรียกจาก constructor ของ LivingEntity ก่อน field ถูกกำหนดค่า จึงต้องเช็ก ready ก่อน
     */
    @Override
    public void setHealth(float value) {
        if (internalHealth) {
            super.setHealth(value);
            return;
        }
        if (!ready || level().isClientSide) return;
        if (value <= 0 && KConfig.COMMON.allowExternalSetHealthKill.get()) {
            forceKill(this.damageSources().genericKill());
        }
    }

    // ================================================================
    //  ระบบดาเมจ
    // ================================================================

    /** แหล่งดาเมจที่บอสอมตะ: ไฟ จมน้ำ พิษ วิเธอร์ แช่แข็ง ตก ฯลฯ */
    public boolean isImmuneToSource(DamageSource s) {
        if (s.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        if (s.is(DamageTypeTags.IS_FIRE) || s.is(DamageTypeTags.IS_DROWNING)
                || s.is(DamageTypeTags.IS_FREEZING) || s.is(DamageTypeTags.IS_FALL)) {
            return true;
        }
        if (s.is(DamageTypes.WITHER) || s.is(DamageTypes.IN_WALL) || s.is(DamageTypes.CACTUS)
                || s.is(DamageTypes.STARVE) || s.is(DamageTypes.SWEET_BERRY_BUSH) || s.is(DamageTypes.CRAMMING)
                || s.is(DamageTypes.FLY_INTO_WALL) || s.is(DamageTypes.DRY_OUT) || s.is(DamageTypes.HOT_FLOOR)
                || s.is(DamageTypes.FALLING_STALACTITE) || s.is(DamageTypes.STALAGMITE)) {
            return true;
        }
        // พิษ/เอฟเฟกต์เวทไม่มีผู้โจมตี
        return s.is(DamageTypes.MAGIC) && s.getEntity() == null && s.getDirectEntity() == null;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource s) {
        return isImmuneToSource(s) || super.isInvulnerableTo(s);
    }

    /**
     * จุดตัดสินดาเมจหลัก: ไม่เรียก super.hurt() จึงไม่มี invulnerableTime
     * ตีรัวได้ทุก tick (ดาเมจ 100-900 ไม่มีคูลดาวน์) ทุกครั้งผ่าน Damage Cap เสมอ
     */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || !ready) return false;
        if (isDeadOrDying() || isRemoved()) return false;
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            boolean kill = (source.is(DamageTypes.GENERIC_KILL) && KConfig.COMMON.allowKillCommand.get())
                    || (source.is(DamageTypes.FELL_OUT_OF_WORLD) && KConfig.COMMON.allowVoidDeath.get());
            if (kill) {
                forceKill(source);
                return true;
            }
            // ดาเมจข้าม invulnerability แบบอื่น (เช่น /damage) ผ่านระบบกันดาเมจตามปกติ
        } else if (isImmuneToSource(source)) {
            return false;
        }
        return applyBossDamage(source, amount);
    }

    /**
     * /kill เรียก Entity.kill() ซึ่งใน vanilla อาจ remove เอนทิตีทันทีโดยไม่ผ่าน hurt()
     * จึง override ให้เคารพ config allowKillCommand และเล่นอนิเมชันตาย
     */
    @Override
    public void kill() {
        if (level().isClientSide || !ready) return;
        if (KConfig.COMMON.allowKillCommand.get()) {
            forceKill(this.damageSources().genericKill());
        }
    }

    /** กรณีมีใครเรียก actuallyHurt ตรงๆ (เช่น mixin ของม็อดอื่น) ก็เข้าระบบเดียวกัน */
    @Override
    protected void actuallyHurt(DamageSource source, float amount) {
        if (!level().isClientSide && ready && !isImmuneToSource(source)) {
            applyBossDamage(source, amount);
        }
    }

    /** Damage Cap -> Bloodlust Adaptation -> Blood Veil -> ลด custom health */
    private boolean applyBossDamage(DamageSource src, float raw) {
        if (!(level() instanceof ServerLevel sl) || isDeadOrDying()) return false;
        Entity attacker = src.getEntity();
        if (attacker == this) return false;
        if (attacker instanceof BloodArmEntity arm && arm.isOwnedBy(this)) return false;
        if (Float.isNaN(raw) || raw <= 0f) return false;

        if (rebirthTicks > 0) { // อมตะช่วง Blood Rebirth
            hurtFeedback(sl, false);
            return false;
        }

        long now = sl.getGameTime();
        // 1) Damage Cap
        double d = Math.min((double) raw, damageCap());
        // 2) Bloodlust Adaptation: ซ้อนทีละชั้นเมื่อโดนตีต่อเนื่อง
        adaptStacks = Math.min(adaptStacks + 1, maxAdaptStacks());
        lastHitTick = now;
        d *= (1.0 - currentResistance());
        // 3) Blood Veil
        boolean veilOnly = false;
        if (veil > 0) {
            double absorbed = Math.min(veil, d);
            veil -= absorbed;
            d -= absorbed;
            veilOnly = d <= 0;
            if (veil <= 0) {
                veil = 0;
                onVeilBroken(sl);
            }
        }
        // 4) ลด custom health
        if (d > 0) {
            hp -= d;
            afterHealthLoss(sl, src);
        }
        if (attacker instanceof Player p) {
            this.lastHurtByPlayer = p;
            this.lastHurtByPlayerTime = 100;
        }
        if (attacker instanceof net.minecraft.world.entity.LivingEntity le) {
            this.setLastHurtByMob(le);
        }
        hurtFeedback(sl, veilOnly);
        syncAll();
        return true;
    }

    private void hurtFeedback(ServerLevel sl, boolean veilHit) {
        long now = sl.getGameTime();
        if (now - lastHurtFx >= 4) {
            lastHurtFx = now;
            if (!veilHit) this.level().broadcastEntityEvent(this, (byte) 2);
            if (now % 3 == 0) {
                sl.playSound(null, getX(), getY() + 6, getZ(),
                        veilHit ? SoundEvents.AMETHYST_BLOCK_HIT : ModRegistry.SND_HURT.get(),
                        SoundSource.HOSTILE, 1.6f, veilHit ? 0.6f : 0.9f + random.nextFloat() * 0.2f);
            }
            BossVfx.get().burst(sl, new Vec3(getX() + (random.nextDouble() - 0.5) * 4, getY() + 3 + random.nextDouble() * 6,
                    getZ() + (random.nextDouble() - 0.5) * 4), 3, 0.5f, 0, 0.1f);
        }
    }

    private void onVeilBroken(ServerLevel sl) {
        sl.playSound(null, getX(), getY() + 6, getZ(), ModRegistry.SND_VEIL_BREAK.get(), SoundSource.HOSTILE, 4f, 1f);
        BossVfx v = BossVfx.get();
        v.ring(sl, position().add(0, 0.2, 0), 10f, 16, 0xFFD060);
        v.burst(sl, position().add(0, 6, 0), 40, 3f, 0, 0.3f);
        v.shake(sl, position(), 0.7f, 8, 60f);
    }

    /** ตรวจเกณฑ์ Blood Rebirth (75/50/25/10%) แต่ละเกณฑ์ทำงานครั้งเดียวต่อการต่อสู้ */
    private void afterHealthLoss(ServerLevel sl, DamageSource src) {
        for (int i = 0; i < REBIRTH_THRESHOLDS.length; i++) {
            if ((rebirthMask & (1 << i)) == 0 && hp <= REBIRTH_THRESHOLDS[i] * maxHp) {
                rebirthMask |= (1 << (i + 1)) - 1; // รวมเกณฑ์ก่อนหน้าที่ถูกข้ามด้วย
                triggerRebirth(sl, i);
                return;
            }
        }
        if (hp <= 0) {
            forceKill(src);
        }
    }

    private void triggerRebirth(ServerLevel sl, int index) {
        var c = KConfig.COMMON;
        double threshold = REBIRTH_THRESHOLDS[index] * maxHp;
        hp = threshold + maxHp * c.rebirthHealPercent.get() / 100.0; // ฟื้นเลือดบางส่วน
        hp = Math.min(hp, maxHp);
        changePhase(Math.max(phase, index + 2));
        rebirthTicks = c.rebirthInvulnTicks.get();
        setFlag(FLAG_REBIRTH, rebirthTicks > 0);
        cancelSkill();
        pending.clear();
        fists.clear();
        triggerAnim("main", "rebirth");
        sl.playSound(null, getX(), getY() + 6, getZ(), ModRegistry.SND_REBIRTH.get(), SoundSource.HOSTILE, 6f, 1f);
        BossVfx v = BossVfx.get();
        double r = c.rebirthShockRadius.get();
        v.ring(sl, position().add(0, 0.2, 0), (float) r, 30, 0xFF1030);
        v.rune(sl, position().add(0, 0.1, 0), 18f, 60, 0xFFC040);
        v.burst(sl, position().add(0, 6, 0), 90, 5f, 1, 0.45f);
        v.flash(sl, position(), 150f, 0xFF2030, 24);
        v.shake(sl, position(), 2.2f, 30, 110f);
        // คลื่นกระแทก
        for (ServerPlayer p : playersIn(sl, position(), r, 40)) {
            bossHit(p, (float) (double) c.rebirthShockDamage.get(), false);
            knock(p, position(), 2.2, 0.9);
        }
    }

    private void changePhase(int newPhase) {
        if (newPhase > phase) {
            phase = newPhase;
        }
        // Blood Veil ฟื้นเต็มทุก phase
        veilMax = maxHp * KConfig.COMMON.veilPercent.get() / 100.0;
        veil = veilMax;
        if (phase >= 5) {
            cooldowns[Skill.DOMAIN.ordinal()] = Math.min(cooldowns[Skill.DOMAIN.ordinal()], 200);
        }
        syncAll();
    }

    /** ฆ่าบอสทันที (ใช้กับ /kill, void, หรือเลือดหมด) */
    private void forceKill(DamageSource src) {
        if (dying) return;
        hp = 0;
        dying = true;
        syncAll(); // vanilla health -> 0 ทำให้ isDeadOrDying() เป็นจริง
        this.die(src);
    }

    @Override
    public void die(DamageSource src) {
        if (!isDeathAllowed()) return; // เลือด custom ยังเหลือ: ห้ามตาย
        if (!level().isClientSide && level() instanceof ServerLevel sl) {
            dying = true;
            cancelSkill();
            discardChildren(sl);
            setFlag(FLAG_DOMAIN, false);
            setFlag(FLAG_REBIRTH, false);
            triggerAnim("main", "death");
            sl.playSound(null, getX(), getY() + 6, getZ(), ModRegistry.SND_DEATH.get(), SoundSource.HOSTILE, 8f, 0.9f);
        }
        super.die(src);
    }

    @Override
    protected void tickDeath() {
        this.deathTime++;
        if (level() instanceof ServerLevel sl) {
            BossVfx v = BossVfx.get();
            if (deathTime % 4 == 0) {
                Vec3 p = new Vec3(getX() + (random.nextDouble() - 0.5) * 6, getY() + random.nextDouble() * 11,
                        getZ() + (random.nextDouble() - 0.5) * 6);
                v.burst(sl, p, 14, 1.6f, random.nextInt(3), 0.25f);
            }
            if (deathTime % 15 == 0) {
                v.ring(sl, position().add(0, 0.2, 0), 8f + deathTime * 0.25f, 22, 0xFF2030);
                v.shake(sl, position(), 0.9f, 10, 80f);
            }
            if (deathTime >= DEATH_TICKS && !isRemoved()) {
                v.ring(sl, position().add(0, 0.2, 0), 40f, 40, 0xFFFFFF);
                v.burst(sl, position().add(0, 6, 0), 160, 7f, 1, 0.6f);
                v.flash(sl, position(), 140f, 0xFFFFFF, 30);
                v.shake(sl, position(), 2.5f, 40, 120f);
                ExperienceOrb.award(sl, position().add(0, 2, 0), XP_REWARD);
                this.remove(Entity.RemovalReason.KILLED);
            }
        }
    }

    protected boolean isAlwaysExperienceDropper() {
        return true;
    }

    // ================================================================
    //  ตัวช่วยโจมตีผู้เล่น (Lifesteal + Enrage)
    // ================================================================
    public boolean bossHit(ServerPlayer p, float base, boolean ignoreIframes) {
        var c = KConfig.COMMON;
        float dmg = (float) (base * c.globalDamageMultiplier.get() * (isEnraged() ? 1.0 + c.enrageBonus.get() : 1.0));
        if (dmg <= 0f) return false;
        if (ignoreIframes) p.invulnerableTime = 0;
        boolean ok = p.hurt(this.damageSources().mobAttack(this), dmg);
        if (ok && !isDeadOrDying()) {
            healBoss(dmg * c.lifestealPerDamage.get()); // Lifesteal
        }
        return ok;
    }

    public void healBoss(double amount) {
        if (amount <= 0 || isDeadOrDying()) return;
        hp = Math.min(maxHp, hp + amount);
        syncAll();
    }

    private void knock(ServerPlayer p, Vec3 from, double horizontal, double vertical) {
        Vec3 d = new Vec3(p.getX() - from.x, 0, p.getZ() - from.z);
        if (d.lengthSqr() < 1.0E-4) d = new Vec3(0, 0, 1);
        d = d.normalize();
        p.setDeltaMovement(d.x * horizontal, vertical, d.z * horizontal);
        p.hurtMarked = true;
    }

    private List<ServerPlayer> playersIn(ServerLevel sl, Vec3 c, double horizontal, double vertical) {
        List<ServerPlayer> out = new ArrayList<>();
        double r2 = horizontal * horizontal;
        for (ServerPlayer p : sl.players()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            double dx = p.getX() - c.x;
            double dz = p.getZ() - c.z;
            if (dx * dx + dz * dz <= r2 && Math.abs(p.getY() - c.y) <= vertical) out.add(p);
        }
        return out;
    }

    // ================================================================
    //  tick
    // ================================================================
    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            clientTick();
        } else if (ready) {
            serverTick();
        }
    }

    private void clientTick() {
        if (isDeadOrDying()) return;
        if (tickCount % 3 == 0) {
            double a = random.nextDouble() * Math.PI * 2;
            double rr = 1.5 + random.nextDouble() * 3.5;
            level().addParticle(ModRegistry.BLOOD_SPARK.get(), getX() + Math.cos(a) * rr, getY() + 1 + random.nextDouble() * 10,
                    getZ() + Math.sin(a) * rr, 0, 0.03, 0);
        }
        if (syncedPhase() >= 3 && tickCount % 5 == 0) {
            level().addParticle(ModRegistry.BLOOD_SMOKE.get(), getX() + (random.nextDouble() - 0.5) * 3, getY() + 10.5,
                    getZ() + (random.nextDouble() - 0.5) * 3, 0, 0.05, 0);
        }
    }

    private void serverTick() {
        if (isDeadOrDying()) return;
        ServerLevel sl = (ServerLevel) level();
        long now = sl.getGameTime();
        clearFire();

        if (tickCount % 5 == 0) updateTarget(sl);
        if (target != null) {
            fightTicks++;
            absentTicks = 0;
        } else {
            absentTicks++;
            if (absentTicks > KConfig.COMMON.resetSeconds.get() * 20 && (hp < maxHp || rebirthMask != 0 || phase != 1)) {
                resetFight(sl);
            }
        }

        // Bloodlust Adaptation: หยุดตีแล้วค่อยๆ ลดทีละชั้น
        if (adaptStacks > 0) {
            long idle = now - lastHitTick;
            var c = KConfig.COMMON;
            if (idle > c.adaptDecayDelayTicks.get() && (idle - c.adaptDecayDelayTicks.get()) % c.adaptDecayIntervalTicks.get() == 0) {
                adaptStacks--;
            }
        }

        // Blood Rebirth (อมตะ)
        if (rebirthTicks > 0) {
            rebirthTicks--;
            if (rebirthTicks == 0) setFlag(FLAG_REBIRTH, false);
            if (rebirthTicks % 8 == 0) {
                BossVfx.get().burst(sl, position().add((random.nextDouble() - 0.5) * 5, 1 + random.nextDouble() * 10,
                        (random.nextDouble() - 0.5) * 5), 8, 1.2f, 1, 0.3f);
            }
        }

        // Enrage
        if (!isEnraged() && fightTicks >= KConfig.COMMON.enrageSeconds.get() * 20) {
            setFlag(FLAG_ENRAGED, true);
            sl.playSound(null, getX(), getY() + 6, getZ(), ModRegistry.SND_ROAR.get(), SoundSource.HOSTILE, 8f, 0.6f);
            BossVfx.get().flash(sl, position(), 150f, 0xFF4000, 30);
            for (ServerPlayer p : sl.players()) {
                if (p.distanceToSqr(this) < 150 * 150) {
                    p.displayClientMessage(Component.literal("§4Kesshura is ENRAGED!"), true);
                }
            }
        }

        // เลือดตามสัดส่วนของ phase (ใช้ phase สูงสุดที่เคยไปถึง)
        int byRatio = hp / maxHp > 0.75 ? 1 : hp / maxHp > 0.5 ? 2 : hp / maxHp > 0.25 ? 3 : hp / maxHp > 0.10 ? 4 : 5;
        if (byRatio > phase) changePhase(byRatio);

        // ลดคูลดาวน์
        double cdSpeed = phase >= 5 ? 2.0 : 1.0;
        for (int i = 0; i < cooldowns.length; i++) {
            if (cooldowns[i] > 0) cooldowns[i] = Math.max(0, cooldowns[i] - (int) Math.ceil(cdSpeed));
        }

        // ฟื้นเลือดจากแขนที่แยกออกมา (Severed Hands)
        if (tickCount % 20 == 0) {
            int hands = countMinions(sl);
            if (hands > 0) {
                healBoss(maxHp * KConfig.COMMON.handHealPercentPerSecond.get() / 100.0 * hands);
                BossVfx.get().burst(sl, position().add(0, 7, 0), 6 * hands, 2f, 0, 0.25f);
            }
        }

        tickPending(sl, now);
        tickZones(sl, now);
        tickWaves(sl, now);
        tickFists(sl);

        // สกิล
        if (stunTicks > 0) {
            stunTicks--;
            if (stunTicks == 0) setFlag(FLAG_STUNNED, false);
        } else if (rebirthTicks == 0) {
            if (current == Skill.NONE) {
                if (target != null) {
                    if (idleTicks > 0) {
                        idleTicks--;
                    } else {
                        chooseSkill(sl);
                    }
                }
            } else {
                tickSkill(sl);
            }
        }
        updateMovement();

        if (tickCount % 4 == 0) syncAll();
    }

    private double speed() {
        double s = 1.0;
        if (phase == 4) s = KConfig.COMMON.phase4Speed.get();
        if (phase >= 5) s = KConfig.COMMON.phase5Speed.get();
        if (isEnraged()) s += 0.25;
        return s;
    }

    private void updateTarget(ServerLevel sl) {
        double best = Double.MAX_VALUE;
        ServerPlayer found = null;
        double range = 110.0;
        for (ServerPlayer p : sl.players()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            double d = p.distanceToSqr(this);
            if (d < range * range && d < best) {
                best = d;
                found = p;
            }
        }
        target = found;
    }

    private void resetFight(ServerLevel sl) {
        cancelSkill();
        discardChildren(sl);
        pending.clear();
        zones.clear();
        waves.clear();
        fists.clear();
        rebirthMask = 0;
        phase = 1;
        adaptStacks = 0;
        fightTicks = 0;
        rebirthTicks = 0;
        stunTicks = 0;
        setFlag(FLAG_ENRAGED, false);
        setFlag(FLAG_REBIRTH, false);
        setFlag(FLAG_STUNNED, false);
        initStats();
    }

    // ================================================================
    //  การเคลื่อนที่ (ไม่ใช้ pathfinding)
    // ================================================================
    @Override
    public void travel(Vec3 travelVector) {
        // ปิดฟิสิกส์เดินของ vanilla: เราเคลื่อนที่เองใน updateMovement()
    }

    /** หาพื้นใต้จุด (x,z): สแกนลงจาก fromY+2 จนเจอบล็อกที่มี collision */
    private double groundY(double x, double z, double fromY) {
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        int y0 = Mth.floor(fromY) + 2;
        int minY = level().getMinBuildHeight();
        for (int y = y0; y >= minY; y--) {
            mp.set(Mth.floor(x), y, Mth.floor(z));
            if (!level().hasChunkAt(mp)) return fromY;
            BlockState st = level().getBlockState(mp);
            if (!st.getCollisionShape(level(), mp).isEmpty()) return y + 1.0;
        }
        return fromY;
    }

    private Vec3 groundPoint(Vec3 p) {
        return new Vec3(p.x, groundY(p.x, p.z, p.y), p.z);
    }

    private double bossGround() {
        double best = groundY(getX(), getZ(), getY());
        double[][] offs = {{3, 0}, {-3, 0}, {0, 3}, {0, -3}};
        for (double[] o : offs) {
            best = Math.max(best, groundY(getX() + o[0], getZ() + o[1], getY()));
        }
        return best;
    }

    private void updateMovement() {
        if (current == Skill.RUSH && tNow >= 24) return; // ช่วงพุ่งควบคุมตำแหน่งเอง
        double hover = hasFlag(FLAG_DOMAIN) ? 4.0 : 0.0;
        double gy = bossGround() + hover;
        double vy = Mth.clamp((gy - getY()) * 0.3, -1.5, 1.5);
        double vx = 0, vz = 0;
        boolean canWalk = current == Skill.NONE && stunTicks == 0 && rebirthTicks == 0 && target != null;
        if (canWalk) {
            Vec3 d = flatDir(position(), target.position());
            double dist = Math.sqrt(distanceToSqr(target.getX(), getY(), target.getZ()));
            if (d != null && dist > 12.0) {
                double sp = KConfig.COMMON.walkSpeed.get() * (phase >= 4 ? 1.3 : 1.0);
                vx = d.x * sp;
                vz = d.z * sp;
            }
            if (d != null) faceDirection(d, 12f);
        } else if (target != null && stunTicks == 0 && current != Skill.NONE && current != Skill.SLASH
                && current != Skill.RUSH && current != Skill.TSUNAMI) {
            Vec3 d = flatDir(position(), target.position());
            if (d != null) faceDirection(d, 8f);
        }
        this.setDeltaMovement(vx, vy, vz);
        this.move(MoverType.SELF, this.getDeltaMovement());
    }

    private void faceDirection(Vec3 d, float maxStep) {
        float want = (float) (Mth.atan2(d.z, d.x) * (180.0 / Math.PI)) - 90.0F;
        float yaw = Mth.approachDegrees(getYRot(), want, maxStep);
        setYRot(yaw);
        this.yBodyRot = yaw;
        this.yHeadRot = yaw;
        setXRot(0);
    }

    private static Vec3 flatDir(Vec3 from, Vec3 to) {
        Vec3 d = new Vec3(to.x - from.x, 0, to.z - from.z);
        return d.lengthSqr() < 1.0E-6 ? null : d.normalize();
    }

    private Vec3 forwardDir() {
        double r = Math.toRadians(getYRot());
        return new Vec3(-Math.sin(r), 0, Math.cos(r));
    }

    // ================================================================
    //  เลือกสกิล + ตัวขับสกิล
    // ================================================================
    private void chooseSkill(ServerLevel sl) {
        List<Skill> pool = new ArrayList<>();
        for (Skill s : Skill.values()) {
            if (s == Skill.NONE || s.minPhase > phase || cooldowns[s.ordinal()] > 0) continue;
            if (s == Skill.SEVERED && countMinions(sl) > 0) continue;
            if (s == Skill.DOMAIN && phase < 5) continue;
            pool.add(s);
        }
        if (pool.contains(Skill.DOMAIN)) { // ไม้ตายมาก่อนเสมอเมื่อพร้อม
            startSkill(sl, Skill.DOMAIN);
            return;
        }
        if (pool.size() > 1) pool.remove(lastSkill);
        if (pool.isEmpty()) {
            idleTicks = 20;
            return;
        }
        startSkill(sl, pool.get(random.nextInt(pool.size())));
    }

    private void startSkill(ServerLevel sl, Skill s) {
        current = s;
        lastSkill = s;
        clock = 0;
        tNow = 0;
        tPrev = 0;
        skillParam = 0;
        cooldowns[s.ordinal()] = s.cooldown();
        skillTotal = s.ticks;
        Vec3 d = target != null ? flatDir(position(), target.position()) : null;
        skillDir = d != null ? d : forwardDir();
        if (s == Skill.SLASH) {
            skillParam = 1 + random.nextInt(3); // 1-3 ครั้ง
            skillTotal = 20 + skillParam * 45;
        }
        if (s == Skill.DOMAIN) {
            skillTotal = 40 + KConfig.COMMON.domainDuration.get() + 60;
        }
        rushHit.clear();
        triggerAnim("main", s.anim);
        sl.playSound(null, getX(), getY() + 6, getZ(), ModRegistry.SND_TELEGRAPH.get(), SoundSource.HOSTILE, 3f, 1f);
    }

    private void endSkill() {
        current = Skill.NONE;
        double gap = KConfig.COMMON.skillGapTicks.get() / speed();
        if (phase >= 5) gap *= 0.5;
        idleTicks = (int) Math.max(8, gap);
    }

    private void cancelSkill() {
        if (current == Skill.DOMAIN && level() instanceof ServerLevel sl) {
            discardPillars(sl);
            setFlag(FLAG_DOMAIN, false);
            if (!dying) triggerAnim("main", "recover");
        }
        current = Skill.NONE;
        idleTicks = 40;
    }

    private void tickSkill(ServerLevel sl) {
        clock += speed();
        tPrev = tNow;
        tNow = (int) clock;
        for (int t = tPrev + 1; t <= tNow && current != Skill.NONE; t++) {
            skillStep(sl, t);
        }
        if (current != Skill.NONE && tNow >= skillTotal) {
            if (current == Skill.DOMAIN) {
                discardPillars(sl);
                setFlag(FLAG_DOMAIN, false);
                triggerAnim("main", "recover"); // ออกจากท่า Domain
            }
            endSkill();
        }
    }

    private void skillStep(ServerLevel sl, int t) {
        var c = KConfig.COMMON;
        BossVfx v = BossVfx.get();
        switch (current) {
            case BARRAGE -> {
                if (t == 1) {
                    for (int i = 0; i < 4; i++) {
                        Vec3 p = groundPoint(position().add(skillDir.scale(7 + 5 * i)));
                        skillPoints[i] = p;
                        v.rune(sl, p.add(0, 0.05, 0), c.barrageRadius.get().floatValue(), 32 + 8 * i, 0xFF1020);
                    }
                }
                int k = t - 30;
                if (k >= 0 && k % 8 == 0 && k / 8 < 4 && skillPoints[k / 8] != null) {
                    slam(sl, skillPoints[k / 8]);
                }
            }
            case GRASP -> {
                if (t == 1 && target != null) {
                    v.rune(sl, groundPoint(target.position()).add(0, 0.05, 0), 3.5f, 32, 0xFF1020);
                }
                if (t == 30 && target != null) {
                    sl.playSound(null, getX(), getY() + 6, getZ(), ModRegistry.SND_GRASP.get(), SoundSource.HOSTILE, 4f, 1f);
                    Vec3 hand = position().add(skillDir.scale(4)).add(0, 7, 0);
                    BloodArmEntity.spawnArm(sl, this, BloodArmEntity.MODE_GRASP, hand,
                            c.graspArmHealth.get(), target.getUUID());
                }
            }
            case SPIKES -> {
                if (t == 1) skillParam = random.nextInt(2);
                if (target == null) return;
                if (skillParam == 0) {
                    if (t >= 25 && t <= 85 && (t - 25) % 3 == 0) {
                        Vec3 lead = target.position().add(target.getDeltaMovement().scale(8));
                        scheduleSpike(sl, groundPoint(new Vec3(lead.x, target.getY(), lead.z)), 14);
                    }
                } else {
                    if (t == 25) spikeRing(sl, target.position(), 5.0, 12, 14);
                    if (t == 45) spikeRing(sl, target.position(), 9.0, 18, 14);
                    if (t == 65) {
                        spikeRing(sl, target.position(), 3.0, 8, 14);
                        scheduleSpike(sl, groundPoint(target.position()), 14);
                    }
                }
            }
            case ROAR -> {
                if (t == 1) v.rune(sl, position().add(0, 0.05, 0), (float) (c.roarRadius.get() * 0.35), 32, 0xFFC040);
                if (t == 30) roar(sl);
            }
            case METEOR -> {
                int n = c.meteorCount.get();
                int interval = Math.max(2, 80 / n);
                int k = t - 30;
                if (k >= 0 && k % interval == 0 && k / interval < n) spawnMeteor(sl, k / interval);
            }
            case SEVERED -> {
                if (t == 1) v.rune(sl, position().add(0, 0.05, 0), 10f, 42, 0xFF1020);
                if (t == 40) spawnMinions(sl);
            }
            case RUSH -> {
                if (t == 1) {
                    Vec3 from = position().add(0, 0.2, 0);
                    v.line(sl, from, from.add(skillDir.scale(c.rushDistance.get())), c.rushWidth.get().floatValue() + 2f, 26);
                }
                if (t >= 2 && t < 24) faceDirection(skillDir, 30f);
                if (t == 24) {
                    sl.playSound(null, getX(), getY() + 6, getZ(), ModRegistry.SND_WHOOSH.get(), SoundSource.HOSTILE, 5f, 0.8f);
                    rushHit.clear();
                }
                if (t >= 24 && t < 34) rushStep(sl);
            }
            case SEA -> {
                if (t == 1) v.rune(sl, groundPoint(position()).add(0, 0.05, 0), c.seaRadius.get().floatValue(), 32, 0xFF1020);
                if (t == 30) {
                    Vec3 center = groundPoint(position());
                    zones.add(new Zone(center, sl.getGameTime(), c.seaDuration.get(), c.seaRadius.get()));
                    v.decal(sl, center.add(0, 0.04, 0), c.seaRadius.get().floatValue(), 1, c.seaDuration.get() + 20);
                    sl.playSound(null, center.x, center.y, center.z, ModRegistry.SND_TSUNAMI.get(), SoundSource.HOSTILE, 4f, 0.6f);
                    v.ring(sl, center.add(0, 0.2, 0), c.seaRadius.get().floatValue(), 30, 0xC01020);
                }
            }
            case TSUNAMI -> tsunamiStep(sl, t);
            case SLASH -> {
                int cycle = (t - 1) / 45;
                int local = (t - 1) % 45;
                if (cycle >= skillParam) return;
                if (local == 0) {
                    Vec3 d = target != null ? flatDir(position(), target.position()) : null;
                    Vec3 dir = d != null ? d : forwardDir();
                    slashDirs[cycle] = dir;
                    faceDirection(dir, 180f);
                    if (cycle > 0) triggerAnim("main", "slash");
                    Vec3 from = position().add(0, 0.2, 0);
                    v.line(sl, from, from.add(dir.scale(c.slashLength.get())), c.slashWidth.get().floatValue(), 22);
                }
                if (local == 20 && slashDirs[cycle] != null) slashExecute(sl, slashDirs[cycle]);
            }
            case FISTS -> {
                if (t == 1) v.rune(sl, position().add(0, 0.05, 0), 12f, 28, 0xFF1020);
                if (t >= 25 && t <= 85 && (t - 25) % 3 == 0) fistVolley(sl, t);
            }
            case DOMAIN -> domainStep(sl, t);
            default -> { }
        }
    }

    // ---------------- Four-Arm Barrage ----------------
    private void slam(ServerLevel sl, Vec3 p) {
        var c = KConfig.COMMON;
        BossVfx v = BossVfx.get();
        double radius = c.barrageRadius.get();
        sl.playSound(null, p.x, p.y, p.z, ModRegistry.SND_SLAM.get(), SoundSource.HOSTILE, 5f, 0.8f + random.nextFloat() * 0.3f);
        v.ring(sl, p.add(0, 0.15, 0), (float) radius, 18, 0xFF2030);
        v.burst(sl, p.add(0, 0.5, 0), 40, (float) (radius * 0.35), 1, 0.4f);
        v.burst(sl, p.add(0, 0.5, 0), 25, (float) (radius * 0.25), 0, 0.5f);
        v.shake(sl, p, 1.3f, 14, 70f);
        BlockBreakQueue.queueSphere(sl, p, c.barrageCrater.get());
        for (ServerPlayer pl : playersIn(sl, p, radius, 8)) {
            bossHit(pl, c.barrageDamage.get().floatValue(), false);
            knock(pl, p, 1.3, 0.85);
        }
    }

    // ---------------- Crimson Spikes ----------------
    private void scheduleSpike(ServerLevel sl, Vec3 pos, int delay) {
        if (pending.size() > 400) return;
        var c = KConfig.COMMON;
        pending.add(new Pending(PENDING_SPIKE, sl.getGameTime() + delay, pos,
                c.spikeRadius.get().floatValue(), c.spikeDamage.get().floatValue()));
        BossVfx.get().rune(sl, pos.add(0, 0.05, 0), c.spikeRadius.get().floatValue() * 1.25f, delay + 1, 0xFF3040);
    }

    private void spikeRing(ServerLevel sl, Vec3 center, double radius, int count, int delay) {
        for (int i = 0; i < count; i++) {
            double a = Math.PI * 2 * i / count;
            scheduleSpike(sl, groundPoint(new Vec3(center.x + Math.cos(a) * radius, center.y, center.z + Math.sin(a) * radius)), delay);
        }
    }

    // ---------------- Asura Roar ----------------
    private void roar(ServerLevel sl) {
        var c = KConfig.COMMON;
        BossVfx v = BossVfx.get();
        double r = c.roarRadius.get();
        sl.playSound(null, getX(), getY() + 8, getZ(), ModRegistry.SND_ROAR.get(), SoundSource.HOSTILE, 10f, 0.8f);
        v.ring(sl, position().add(0, 0.2, 0), (float) r, 30, 0xFFC040);
        v.ring(sl, position().add(0, 0.2, 0), (float) (r * 0.6), 24, 0xFF2030);
        v.burst(sl, position().add(0, 9, 0), 60, 3f, 0, 0.3f);
        v.shake(sl, position(), 2.0f, 40, (float) (r * 3));
        v.roarScreen(sl, position(), (float) (r * 2), 60);
        for (ServerPlayer p : playersIn(sl, position(), r, 60)) {
            double dist = Math.sqrt(p.distanceToSqr(this));
            double f = 1.0 - Math.min(0.6, dist / r * 0.6);
            bossHit(p, (float) (c.roarDamage.get() * f), false);
            knock(p, position(), 2.0 * f + 0.4, 0.6);
            p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false, false));
        }
    }

    // ---------------- Blood Meteor ----------------
    private void spawnMeteor(ServerLevel sl, int index) {
        var c = KConfig.COMMON;
        List<ServerPlayer> ps = playersIn(sl, position(), 100, 80);
        if (ps.isEmpty()) return;
        ServerPlayer who = (index % 2 == 0 && target != null) ? target : ps.get(random.nextInt(ps.size()));
        double off = index == 0 ? 0 : 12;
        double a = random.nextDouble() * Math.PI * 2;
        double r = random.nextDouble() * off;
        Vec3 spot = groundPoint(new Vec3(who.getX() + Math.cos(a) * r, who.getY(), who.getZ() + Math.sin(a) * r));
        int fall = 40;
        float radius = c.meteorRadius.get().floatValue();
        if (pending.size() > 400) return;
        pending.add(new Pending(PENDING_METEOR, sl.getGameTime() + fall, spot, radius, c.meteorDamage.get().floatValue()));
        BossVfx.get().rune(sl, spot.add(0, 0.05, 0), radius, fall + 1, 0xFF2010);
        BossVfx.get().meteor(sl, spot, 55f, radius, fall);
        sl.playSound(null, spot.x, spot.y + 20, spot.z, ModRegistry.SND_WHOOSH.get(), SoundSource.HOSTILE, 3f, 0.6f);
    }

    // ---------------- Severed Hands ----------------
    private void spawnMinions(ServerLevel sl) {
        var c = KConfig.COMMON;
        for (int i = 0; i < 4; i++) {
            double a = Math.PI / 4 + Math.PI / 2 * i;
            Vec3 p = position().add(Math.cos(a) * 9, 4, Math.sin(a) * 9);
            BloodArmEntity.spawnArm(sl, this, BloodArmEntity.MODE_MINION, p, c.handHealth.get(), null);
            BossVfx.get().burst(sl, p, 30, 1.5f, 1, 0.3f);
        }
        sl.playSound(null, getX(), getY() + 6, getZ(), ModRegistry.SND_ROAR.get(), SoundSource.HOSTILE, 4f, 1.3f);
    }

    private int countMinions(ServerLevel sl) {
        int n = 0;
        for (BloodArmEntity a : sl.getEntitiesOfClass(BloodArmEntity.class, getBoundingBox().inflate(120, 60, 120))) {
            if (a.isAlive() && a.isOwnedBy(this) && a.getMode() == BloodArmEntity.MODE_MINION) n++;
        }
        return n;
    }

    // ---------------- Crimson Rush ----------------
    private void rushStep(ServerLevel sl) {
        var c = KConfig.COMMON;
        double step = c.rushDistance.get() / 10.0;
        Vec3 from = position();
        Vec3 to = from.add(skillDir.scale(step));
        double tr = c.rushTunnel.get();
        Vec3 off = new Vec3(0, tr * 0.9, 0);
        BlockBreakQueue.queueTunnel(sl, from.add(off), to.add(off), tr);
        this.setPos(to.x, to.y, to.z);
        faceDirection(skillDir, 180f);
        BossVfx v = BossVfx.get();
        if (tNow % 2 == 0) v.decal(sl, groundPoint(to).add(0, 0.04, 0), 3.2f, 0, 260);
        v.burst(sl, to.add(0, 3, 0), 12, 2.5f, 2, 0.1f);
        AABB box = getBoundingBox().inflate(c.rushWidth.get() / 2.0, 0, c.rushWidth.get() / 2.0);
        for (ServerPlayer p : sl.getEntitiesOfClass(ServerPlayer.class, box)) {
            if (p.isSpectator() || !rushHit.add(p.getUUID())) continue;
            bossHit(p, c.rushDamage.get().floatValue(), false);
            knock(p, to.subtract(skillDir.scale(2)), 1.8, 0.7);
        }
        if (tNow % 4 == 0) v.shake(sl, to, 0.8f, 6, 60f);
    }

    // ---------------- Blood Tsunami ----------------
    private void tsunamiStep(ServerLevel sl, int t) {
        var c = KConfig.COMMON;
        BossVfx v = BossVfx.get();
        double arena = c.arenaRadius.get();
        if (t == 1) {
            double a = random.nextDouble() * Math.PI * 2;
            Vec3 out = new Vec3(Math.cos(a), 0, Math.sin(a));
            skillDir = out.scale(-1); // ทิศที่คลื่นวิ่งเข้าหากลางสนาม
            Vec3 center = groundPoint(position());
            skillPoints[0] = new Vec3(center.x + out.x * arena, center.y, center.z + out.z * arena);
            skillPoints[1] = center;
            v.line(sl, skillPoints[0].add(0, 0.15, 0), skillPoints[0].add(skillDir.scale(arena * 2)).add(0, 0.15, 0),
                    (float) (arena * 1.6), 42);
            sl.playSound(null, center.x, center.y, center.z, ModRegistry.SND_TSUNAMI.get(), SoundSource.HOSTILE, 6f, 0.7f);
        }
        if (t == 40 && skillPoints[0] != null) {
            double speed = c.tsunamiSpeed.get();
            double halfW = arena * 0.8;
            int life = (int) (arena * 2 / speed) + 10;
            double baseY = skillPoints[1].y;
            waves.add(new Wave(skillPoints[0], skillDir, speed, halfW, c.tsunamiHeight.get(), baseY, sl.getGameTime(), life));
            v.wave(sl, new Vec3(skillPoints[0].x, baseY, skillPoints[0].z), skillDir.x * speed, skillDir.z * speed,
                    (float) halfW, c.tsunamiHeight.get().floatValue(), life);
            v.shake(sl, skillPoints[1], 1.0f, 50, 100f);
        }
    }

    private void tickWaves(ServerLevel sl, long now) {
        if (waves.isEmpty()) return;
        var c = KConfig.COMMON;
        for (Iterator<Wave> it = waves.iterator(); it.hasNext(); ) {
            Wave w = it.next();
            long age = now - w.born;
            if (age > w.life) {
                it.remove();
                continue;
            }
            Vec3 front = w.start.add(w.dir.scale(w.speed * age));
            Vec3 perp = new Vec3(-w.dir.z, 0, w.dir.x);
            for (ServerPlayer p : sl.players()) {
                if (p.isSpectator() || !p.isAlive() || w.hit.contains(p.getUUID())) continue;
                Vec3 rel = new Vec3(p.getX() - front.x, 0, p.getZ() - front.z);
                double along = rel.dot(w.dir);
                double side = rel.dot(perp);
                // ยืนสูงกว่าความสูงคลื่น = ปลอดภัย (ขึ้นที่สูง/กระโดดข้ามได้ถ้าสูงพอ)
                double rise = p.getY() - w.baseY;
                if (Math.abs(along) <= 2.5 + w.speed && Math.abs(side) <= w.halfWidth && rise < w.height - 0.3 && rise > -10) {
                    w.hit.add(p.getUUID());
                    bossHit(p, c.tsunamiDamage.get().floatValue(), false);
                    Vec3 push = w.dir.scale(1.8);
                    p.setDeltaMovement(push.x, 0.8, push.z);
                    p.hurtMarked = true;
                }
            }
            if (age % 3 == 0) {
                double sideOff = (random.nextDouble() * 2 - 1) * w.halfWidth;
                Vec3 pt = front.add(perp.scale(sideOff));
                BossVfx.get().burst(sl, new Vec3(pt.x, w.baseY + 1, pt.z), 6, 1.5f, 2, 0.2f);
            }
        }
    }

    // ---------------- Blood Moon Slash ----------------
    private void slashExecute(ServerLevel sl, Vec3 dir) {
        var c = KConfig.COMMON;
        BossVfx v = BossVfx.get();
        double len = c.slashLength.get();
        double width = c.slashWidth.get();
        Vec3 origin = position();
        float yaw = (float) (Mth.atan2(dir.z, dir.x) * (180.0 / Math.PI));
        sl.playSound(null, getX(), getY() + 6, getZ(), ModRegistry.SND_SLASH.get(), SoundSource.HOSTILE, 6f, 0.8f);
        v.slash(sl, origin.add(0, 0.5, 0), yaw, (float) len, (float) width, 24);
        v.shake(sl, origin, 1.5f, 16, 90f);
        BlockBreakQueue.queueGroove(sl, origin, dir, len, 2.5, c.slashDepth.get());
        Vec3 perp = new Vec3(-dir.z, 0, dir.x);
        for (ServerPlayer p : sl.players()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            Vec3 rel = new Vec3(p.getX() - origin.x, 0, p.getZ() - origin.z);
            double along = rel.dot(dir);
            double side = rel.dot(perp);
            if (along >= -2 && along <= len && Math.abs(side) <= width / 2.0 && Math.abs(p.getY() - origin.y) < 12) {
                bossHit(p, c.slashDamage.get().floatValue(), false);
                knock(p, p.position().subtract(perp.scale(side)), 1.2, 0.7);
            }
        }
    }

    // ---------------- Thousand Fists ----------------
    private void fistVolley(ServerLevel sl, int t) {
        if (target == null || fists.size() > 100) return;
        Vec3 look = forwardDir();
        Vec3 right = new Vec3(-look.z, 0, look.x);
        double[][] arms = {{-6, 10}, {6, 10}, {-5, 6.5}, {5, 6.5}};
        Vec3 eye = target.getEyePosition();
        var c = KConfig.COMMON;
        for (double[] a : arms) {
            Vec3 start = position().add(right.scale(a[0])).add(0, a[1], 0).add(look.scale(2.5));
            Vec3 dir = eye.subtract(start).normalize().add(
                    (random.nextDouble() - 0.5) * 0.14, (random.nextDouble() - 0.5) * 0.14, (random.nextDouble() - 0.5) * 0.14).normalize();
            Vec3 vel = dir.scale(2.4);
            fists.add(new Fist(start, vel, 28));
            BossVfx.get().fist(sl, start, vel, 28);
        }
        if ((t - 25) % 6 == 0) {
            sl.playSound(null, getX(), getY() + 6, getZ(), ModRegistry.SND_WHOOSH.get(), SoundSource.HOSTILE, 3f, 1.4f);
        }
    }

    private void tickFists(ServerLevel sl) {
        if (fists.isEmpty()) return;
        var c = KConfig.COMMON;
        for (Iterator<Fist> it = fists.iterator(); it.hasNext(); ) {
            Fist f = it.next();
            f.pos = f.pos.add(f.vel);
            if (--f.life <= 0) {
                it.remove();
                continue;
            }
            BlockPos bp = BlockPos.containing(f.pos);
            boolean blocked = level().hasChunkAt(bp) && !level().getBlockState(bp).getCollisionShape(level(), bp).isEmpty();
            boolean hit = false;
            for (ServerPlayer p : sl.getEntitiesOfClass(ServerPlayer.class, new AABB(f.pos, f.pos).inflate(1.8))) {
                if (p.isSpectator()) continue;
                bossHit(p, c.fistDamage.get().floatValue(), false);
                hit = true;
                break;
            }
            if (hit || blocked) {
                BossVfx.get().burst(sl, f.pos, 12, 0.9f, 1, 0.15f);
                if (blocked) BlockBreakQueue.queueSphere(sl, f.pos, 1.6);
                it.remove();
            }
        }
    }

    // ---------------- Crimson Domain (phase 5) ----------------
    private void domainStep(ServerLevel sl, int t) {
        var c = KConfig.COMMON;
        BossVfx v = BossVfx.get();
        int duration = c.domainDuration.get();
        if (t == 1) {
            setFlag(FLAG_DOMAIN, true);
            v.domain(sl, position(), true, 14f);
            sl.playSound(null, getX(), getY() + 6, getZ(), ModRegistry.SND_DOMAIN.get(), SoundSource.HOSTILE, 10f, 0.8f);
        }
        if (t == 40) {
            pillarIds.clear();
            for (int i = 0; i < 4; i++) {
                double a = Math.PI / 4 + Math.PI / 2 * i;
                Vec3 p = groundPoint(position().add(Math.cos(a) * 14, 0, Math.sin(a) * 14));
                BloodArmEntity pillar = BloodArmEntity.spawnArm(sl, this, BloodArmEntity.MODE_PILLAR, p, c.pillarHealth.get(), null);
                if (pillar != null) pillarIds.add(pillar.getUUID());
                v.rune(sl, p.add(0, 0.05, 0), 5f, 60, 0xFF1020);
                v.ring(sl, p.add(0, 0.2, 0), 8f, 20, 0xFF2030);
            }
            domainEndTick = 40 + duration;
            v.shake(sl, position(), 1.5f, 20, 100f);
        }
        if (t > 40 && t <= domainEndTick) {
            int alive = countPillars(sl);
            int remaining = domainEndTick - t;
            if (t % 10 == 0) {
                Component msg = Component.literal("§c✦ Crimson Domain ✦ §fเสาเลือดเหลือ §e" + alive + "§f ต้น  เหลือเวลา §c" + (remaining / 20 + 1) + "s");
                for (ServerPlayer p : sl.players()) {
                    if (p.distanceToSqr(this) < 120 * 120) p.displayClientMessage(msg, true);
                }
            }
            if (t % 60 == 0 && remaining > 40) { // แรงกดดันระหว่างรอ: อุกกาบาตเล็ก
                spawnMeteor(sl, 0);
                spawnMeteor(sl, 1);
            }
            if (alive == 0) {
                domainBroken(sl);
                return;
            }
            if (t == domainEndTick) {
                domainUltimate(sl);
            }
        }
    }

    private int countPillars(ServerLevel sl) {
        int n = 0;
        for (UUID id : pillarIds) {
            if (sl.getEntity(id) instanceof BloodArmEntity a && a.isAlive()) n++;
        }
        return n;
    }

    private void discardPillars(ServerLevel sl) {
        for (UUID id : pillarIds) {
            Entity e = sl.getEntity(id);
            if (e != null) e.discard();
        }
        pillarIds.clear();
    }

    /** ผู้เล่นทำลายเสาครบ: Domain พัง บอสเสียโล่ เสียเลือด และมึนงง */
    private void domainBroken(ServerLevel sl) {
        var c = KConfig.COMMON;
        BossVfx v = BossVfx.get();
        setFlag(FLAG_DOMAIN, false);
        v.domain(sl, position(), false, 14f);
        v.shake(sl, position(), 2.0f, 30, 110f);
        sl.playSound(null, getX(), getY() + 6, getZ(), ModRegistry.SND_VEIL_BREAK.get(), SoundSource.HOSTILE, 8f, 0.6f);
        veil = 0;
        hp = Math.max(1.0, hp - maxHp * c.domainBreakDamagePercent.get() / 100.0);
        stunTicks = c.domainStunTicks.get();
        if (stunTicks > 0) setFlag(FLAG_STUNNED, true);
        triggerAnim("main", "stagger");
        pillarIds.clear();
        current = Skill.NONE;
        idleTicks = 60;
        syncAll();
        for (ServerPlayer p : sl.players()) {
            if (p.distanceToSqr(this) < 120 * 120) p.displayClientMessage(Component.literal("§a✦ Crimson Domain ถูกทำลาย! ✦"), true);
        }
    }

    /** หมดเวลา: ไม้ตายดาเมจมหาศาล */
    private void domainUltimate(ServerLevel sl) {
        var c = KConfig.COMMON;
        BossVfx v = BossVfx.get();
        sl.playSound(null, getX(), getY() + 6, getZ(), ModRegistry.SND_ROAR.get(), SoundSource.HOSTILE, 12f, 0.5f);
        v.ring(sl, position().add(0, 0.2, 0), 100f, 50, 0xFF0010);
        v.ring(sl, position().add(0, 0.2, 0), 60f, 40, 0xFFFFFF);
        v.flash(sl, position(), 160f, 0xFF0010, 40);
        v.shake(sl, position(), 3.0f, 60, 140f);
        v.roarScreen(sl, position(), 160f, 80);
        for (ServerPlayer p : playersIn(sl, position(), 100, 100)) {
            bossHit(p, c.domainUltimateDamage.get().floatValue(), true);
            knock(p, position(), 2.5, 1.0);
        }
        discardPillars(sl);
        setFlag(FLAG_DOMAIN, false);
        v.domain(sl, position(), false, 14f);
    }

    // ---------------- เหตุการณ์ที่ตั้งเวลาไว้ / โซน ----------------
    private void tickPending(ServerLevel sl, long now) {
        if (pending.isEmpty()) return;
        var c = KConfig.COMMON;
        BossVfx v = BossVfx.get();
        for (Iterator<Pending> it = pending.iterator(); it.hasNext(); ) {
            Pending p = it.next();
            if (now < p.due()) continue;
            it.remove();
            if (p.kind() == PENDING_SPIKE) {
                v.spike(sl, p.pos(), 7f, p.radius(), 26);
                v.burst(sl, p.pos().add(0, 0.3, 0), 10, 1.2f, 1, 0.3f);
                sl.playSound(null, p.pos().x, p.pos().y, p.pos().z, ModRegistry.SND_SPIKE.get(), SoundSource.HOSTILE, 1.5f, 0.9f + random.nextFloat() * 0.3f);
                for (ServerPlayer pl : playersIn(sl, p.pos(), p.radius(), 4)) {
                    bossHit(pl, p.damage(), false);
                    pl.setDeltaMovement(pl.getDeltaMovement().x, 0.95, pl.getDeltaMovement().z);
                    pl.hurtMarked = true;
                }
            } else {
                Vec3 s = p.pos();
                sl.playSound(null, s.x, s.y, s.z, ModRegistry.SND_METEOR.get(), SoundSource.HOSTILE, 6f, 0.9f);
                v.ring(sl, s.add(0, 0.15, 0), p.radius() * 1.3f, 16, 0xFF5020);
                v.burst(sl, s.add(0, 0.6, 0), 60, p.radius() * 0.4f, 1, 0.5f);
                v.burst(sl, s.add(0, 0.6, 0), 40, p.radius() * 0.3f, 0, 0.6f);
                v.shake(sl, s, 1.4f, 14, 80f);
                BlockBreakQueue.queueSphere(sl, s, c.meteorCrater.get());
                for (ServerPlayer pl : playersIn(sl, s, p.radius(), 8)) {
                    bossHit(pl, p.damage(), false);
                    knock(pl, s, 1.3, 0.8);
                }
            }
        }
    }

    private void tickZones(ServerLevel sl, long now) {
        if (zones.isEmpty()) return;
        var c = KConfig.COMMON;
        for (Iterator<Zone> it = zones.iterator(); it.hasNext(); ) {
            Zone z = it.next();
            long age = now - z.start;
            if (age > z.duration) {
                it.remove();
                continue;
            }
            double r = z.radius * Math.min(1.0, age / 30.0);
            if (age % 10 == 0) {
                for (ServerPlayer p : playersIn(sl, z.center, r, 4)) {
                    p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 25, c.seaSlowAmplifier.get(), false, false, true));
                    bossHit(p, c.seaDamage.get().floatValue(), true);
                }
                double a = random.nextDouble() * Math.PI * 2;
                double rr = random.nextDouble() * r;
                BossVfx.get().burst(sl, z.center.add(Math.cos(a) * rr, 0.3, Math.sin(a) * rr), 4, 0.6f, 2, 0.2f);
            }
        }
    }

    private void discardChildren(ServerLevel sl) {
        for (BloodArmEntity a : sl.getEntitiesOfClass(BloodArmEntity.class, getBoundingBox().inflate(150, 80, 150))) {
            if (a.isOwnedBy(this)) a.discard();
        }
        pillarIds.clear();
    }

    // ================================================================
    //  คุณสมบัติเอนทิตีทั่วไป (กันน็อกแบ็ก, อมตะต่อเอฟเฟกต์, ไม่ despawn)
    // ================================================================
    @Override public boolean isPushable() { return false; }
    @Override public void push(Entity e) { }
    @Override public void push(double x, double y, double z) { }
    @Override public void knockback(double strength, double x, double z) { } // กันน็อกแบ็ก 100%
    @Override public boolean canBeAffected(MobEffectInstance effect) { return false; }
    @Override public boolean addEffect(MobEffectInstance effect, Entity source) { return false; }
    @Override public boolean canBreatheUnderwater() { return true; }
    @Override public boolean isPushedByFluid() { return false; }
    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override public void checkDespawn() { }
    @Override public boolean canBeLeashed(Player p) { return false; }
    @Override public boolean fireImmune() { return true; }
    @Override public boolean isOnFire() { return false; }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return super.getDimensions(pose);
    }

    /** ขยายกรอบการเรนเดอร์ให้ครอบแขนเลือดที่ลอยอยู่ด้านข้าง */
    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(8.0, 3.0, 8.0);
    }

    @Override protected float getSoundVolume() { return 4.0F; }
    @Override protected SoundEvent getAmbientSound() { return ModRegistry.SND_AMBIENT.get(); }
    @Override protected SoundEvent getHurtSound(DamageSource s) { return ModRegistry.SND_HURT.get(); }
    @Override protected SoundEvent getDeathSound() { return ModRegistry.SND_DEATH.get(); }

    // ================================================================
    //  บันทึก / โหลด
    // ================================================================
    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putDouble("KHp", hp);
        tag.putDouble("KMax", maxHp);
        tag.putDouble("KVeil", veil);
        tag.putInt("KMask", rebirthMask);
        tag.putInt("KPhase", phase);
        tag.putInt("KFight", fightTicks);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("KHp")) {
            double savedMax = tag.getDouble("KMax");
            double cfgMax = KConfig.COMMON.maxHealth.get();
            double ratio = savedMax > 0 ? tag.getDouble("KHp") / savedMax : 1.0;
            maxHp = cfgMax;
            hp = Mth.clamp(ratio * cfgMax, 1.0, cfgMax);
            veilMax = maxHp * KConfig.COMMON.veilPercent.get() / 100.0;
            veil = Mth.clamp(tag.getDouble("KVeil"), 0.0, veilMax);
            rebirthMask = tag.getInt("KMask");
            phase = Math.max(1, tag.getInt("KPhase"));
            fightTicks = tag.getInt("KFight");
            syncAll();
        }
    }

    // ================================================================
    //  GeckoLib
    // ================================================================
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.kesshura.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.kesshura.walk");

    private static RawAnimation once(String name) {
        return RawAnimation.begin().then("animation.kesshura." + name, Animation.LoopType.PLAY_ONCE);
    }

    private static RawAnimation hold(String name) {
        return RawAnimation.begin().then("animation.kesshura." + name, Animation.LoopType.HOLD_ON_LAST_FRAME);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 4, this::predicate)
                .triggerableAnim("barrage", once("barrage"))
                .triggerableAnim("grasp", once("grasp"))
                .triggerableAnim("spikes", once("spikes"))
                .triggerableAnim("roar", once("roar"))
                .triggerableAnim("meteor", once("meteor"))
                .triggerableAnim("severed", once("severed"))
                .triggerableAnim("rush", once("rush"))
                .triggerableAnim("sea", once("sea"))
                .triggerableAnim("tsunami", once("tsunami"))
                .triggerableAnim("slash", once("slash"))
                .triggerableAnim("fists", once("fists"))
                .triggerableAnim("domain", once("domain"))
                .triggerableAnim("recover", once("recover"))
                .triggerableAnim("rebirth", once("rebirth"))
                .triggerableAnim("stagger", once("stagger"))
                .triggerableAnim("death", hold("death"))
                // keyframe ในไฟล์ animation ผูกเสียง/particle กับจังหวะอนิเมชัน
                .setSoundKeyframeHandler(ev -> KeyframeHooks.sound(ev.getAnimatable(), ev.getKeyframeData().getSound()))
                .setCustomInstructionKeyframeHandler(ev -> KeyframeHooks.instruction(ev.getAnimatable(), ev.getKeyframeData().getInstructions())));
    }

    private PlayState predicate(AnimationState<KesshuraEntity> state) {
        if (isDeadOrDying()) return state.setAndContinue(hold("death"));
        return state.setAndContinue(state.isMoving() ? WALK : IDLE);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
