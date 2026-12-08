package com.kesshura.entity;

import com.kesshura.config.KConfig;
import com.kesshura.registry.ModRegistry;
import com.kesshura.vfx.BossVfx;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.UUID;

/**
 * แขนเลือด / เสาเลือด (เอนทิตีลูกของ Kesshura) ใช้ 3 โหมด:
 *  - MODE_GRASP  : Crimson Grasp  แขนพุ่งไปคว้าผู้เล่น ลากมาหาบอสแล้วบีบ (ตีแขนให้ตายเพื่อหลุด)
 *  - MODE_MINION : Severed Hands  แขนแยกเป็นลูกน้อง ถ้ายังไม่ตายบอสจะฟื้นเลือดเรื่อยๆ
 *  - MODE_PILLAR : Crimson Domain เสาเลือดที่ต้องทำลายภายในเวลาที่กำหนด
 * เลือดเป็น double ของตัวเอง ไม่มี i-frame (ตีรัวได้) และไม่ถูกบันทึกลงโลก
 */
public class BloodArmEntity extends Mob implements GeoEntity, Enemy {
    public static final int MODE_GRASP = 0;
    public static final int MODE_MINION = 1;
    public static final int MODE_PILLAR = 2;

    private static final EntityDataAccessor<Integer> D_MODE = SynchedEntityData.defineId(BloodArmEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> D_STATE = SynchedEntityData.defineId(BloodArmEntity.class, EntityDataSerializers.INT);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private UUID owner;
    private UUID targetId;
    private double hp = 100;
    private int age;
    private int stage;
    private int squeezeTicks;
    private int attackCd;
    private long lastHurtFx = -100;
    private Vec3 anchor = Vec3.ZERO;

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.FOLLOW_RANGE, 96.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    public BloodArmEntity(EntityType<? extends BloodArmEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.noCulling = true;
        this.setNoGravity(true);
    }

    /** สร้างแขน/เสาเลือดของบอส */
    public static BloodArmEntity spawnArm(ServerLevel sl, KesshuraEntity boss, int mode, Vec3 pos, double hp, UUID targetPlayer) {
        BloodArmEntity a = ModRegistry.BLOOD_ARM.get().create(sl);
        if (a == null) return null;
        a.entityData.set(D_MODE, mode);
        a.refreshDimensions();
        a.owner = boss.getUUID();
        a.hp = hp;
        a.targetId = targetPlayer;
        a.moveTo(pos.x, pos.y, pos.z, boss.getYRot(), 0f);
        a.setYHeadRot(boss.getYRot());
        a.yBodyRot = boss.getYRot();
        sl.addFreshEntity(a);
        return a;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(D_MODE, MODE_GRASP);
        this.entityData.define(D_STATE, 0);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (D_MODE.equals(key)) refreshDimensions();
    }

    public int getMode() { return this.entityData.get(D_MODE); }
    public int getArmState() { return this.entityData.get(D_STATE); }
    public double getArmHealth() { return hp; }
    public boolean isOwnedBy(KesshuraEntity boss) { return owner != null && owner.equals(boss.getUUID()); }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        switch (getMode()) {
            case MODE_PILLAR: return EntityDimensions.fixed(3.0F, 10.0F);
            case MODE_MINION: return EntityDimensions.fixed(2.8F, 5.0F);
            default: return EntityDimensions.fixed(2.4F, 4.0F);
        }
    }

    // ---------------- ดาเมจ ----------------
    public boolean isImmuneToSource(DamageSource s) {
        if (s.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        if (s.is(DamageTypeTags.IS_FIRE) || s.is(DamageTypeTags.IS_DROWNING)
                || s.is(DamageTypeTags.IS_FREEZING) || s.is(DamageTypeTags.IS_FALL)) {
            return true;
        }
        if (s.is(DamageTypes.WITHER) || s.is(DamageTypes.IN_WALL) || s.is(DamageTypes.CACTUS) || s.is(DamageTypes.CRAMMING)) {
            return true;
        }
        return s.is(DamageTypes.MAGIC) && s.getEntity() == null && s.getDirectEntity() == null;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved()) return false;
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            destroyArm();
            return true;
        }
        if (isImmuneToSource(source)) return false;
        Entity atk = source.getEntity();
        if (atk instanceof KesshuraEntity || atk instanceof BloodArmEntity) return false;
        if (Float.isNaN(amount) || amount <= 0f) return false;
        hp -= amount; // ไม่มี i-frame: ตีรัวได้
        long now = level().getGameTime();
        if (now - lastHurtFx >= 3) {
            lastHurtFx = now;
            level().broadcastEntityEvent(this, (byte) 2);
            if (level() instanceof ServerLevel sl) {
                BossVfx.get().burst(sl, position().add(0, getBbHeight() * 0.5, 0), 5, 0.6f, 0, 0.1f);
            }
        }
        if (hp <= 0) destroyArm();
        return true;
    }

    @Override
    protected void actuallyHurt(DamageSource source, float amount) {
        if (!level().isClientSide) hurt(source, amount);
    }

    private void destroyArm() {
        if (isRemoved()) return;
        if (level() instanceof ServerLevel sl) {
            Vec3 c = position().add(0, getBbHeight() * 0.5, 0);
            BossVfx v = BossVfx.get();
            v.burst(sl, c, 50, 1.8f, 1, 0.35f);
            v.burst(sl, c, 30, 1.2f, 0, 0.4f);
            v.ring(sl, position().add(0, 0.2, 0), 5f, 14, 0xFF3040);
            v.shake(sl, position(), 0.6f, 8, 50f);
            sl.playSound(null, getX(), getY(), getZ(), ModRegistry.SND_VEIL_BREAK.get(), SoundSource.HOSTILE, 3f, 1.2f);
        }
        this.discard();
    }

    // ---------------- tick ----------------
    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            clientTick();
        } else if (level() instanceof ServerLevel sl) {
            serverTick(sl);
        }
    }

    private void clientTick() {
        int q = (int) Math.max(1, Math.round(3 / KConfig.CLIENT.quality.get().factor));
        if (tickCount % q == 0) {
            double h = getMode() == MODE_PILLAR ? 5 + random.nextDouble() * 5 : getBbHeight() * random.nextDouble();
            level().addParticle(ModRegistry.BLOOD_SPARK.get(), getX() + (random.nextDouble() - 0.5) * getBbWidth(),
                    getY() + h, getZ() + (random.nextDouble() - 0.5) * getBbWidth(), 0, 0.04, 0);
        }
    }

    private KesshuraEntity ownerBoss(ServerLevel sl) {
        if (owner == null) return null;
        return sl.getEntity(owner) instanceof KesshuraEntity k ? k : null;
    }

    private void serverTick(ServerLevel sl) {
        age++;
        clearFire();
        KesshuraEntity boss = null;
        if (age % 10 == 1) {
            boss = ownerBoss(sl);
            if (boss == null || boss.isDeadOrDying()) {
                discard();
                return;
            }
        }
        if (boss == null) boss = ownerBoss(sl);
        if (boss == null) return;
        if (attackCd > 0) attackCd--;
        switch (getMode()) {
            case MODE_GRASP -> tickGrasp(sl, boss);
            case MODE_MINION -> tickMinion(sl, boss);
            default -> tickPillar(sl);
        }
    }

    private void moveBy(Vec3 v) {
        this.setDeltaMovement(v);
        this.move(MoverType.SELF, v);
        if (v.horizontalDistanceSqr() > 1.0E-4) {
            float yaw = (float) (Mth.atan2(v.z, v.x) * (180.0 / Math.PI)) - 90.0F;
            setYRot(yaw);
            this.yBodyRot = yaw;
            this.yHeadRot = yaw;
        }
    }

    private void faceTo(Vec3 p) {
        Vec3 d = p.subtract(position());
        if (d.horizontalDistanceSqr() < 1.0E-4) return;
        float yaw = (float) (Mth.atan2(d.z, d.x) * (180.0 / Math.PI)) - 90.0F;
        setYRot(yaw);
        this.yBodyRot = yaw;
        this.yHeadRot = yaw;
    }

    private void setStage(int s) {
        stage = s;
        this.entityData.set(D_STATE, s);
    }

    /** Crimson Grasp: 0 พุ่งไปหาผู้เล่น, 1 ลากกลับมาหาบอส, 2 บีบ */
    private void tickGrasp(ServerLevel sl, KesshuraEntity boss) {
        var c = KConfig.COMMON;
        ServerPlayer p = null;
        if (targetId != null && sl.getPlayerByUUID(targetId) instanceof ServerPlayer sp) p = sp;
        if (p == null || !p.isAlive() || p.isSpectator() || age > 320) {
            destroyArm();
            return;
        }
        if (stage == 0) {
            Vec3 goal = p.position().add(0, p.getBbHeight() * 0.5, 0);
            Vec3 d = goal.subtract(position());
            double dist = d.length();
            if (dist < 2.8) {
                setStage(1);
                Vec3 dir = new Vec3(getX() - boss.getX(), 0, getZ() - boss.getZ());
                dir = dir.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : dir.normalize();
                anchor = new Vec3(boss.getX() + dir.x * 8.5, boss.getY() + 3.0, boss.getZ() + dir.z * 8.5);
                sl.playSound(null, getX(), getY(), getZ(), ModRegistry.SND_GRASP.get(), SoundSource.HOSTILE, 3f, 0.8f);
                BossVfx.get().burst(sl, goal, 25, 1.2f, 1, 0.3f);
            } else {
                moveBy(d.normalize().scale(Math.min(1.9, dist)));
            }
        } else if (stage == 1) {
            Vec3 d = anchor.subtract(position());
            if (d.length() < 1.6) {
                setStage(2);
                squeezeTicks = 0;
            } else {
                moveBy(d.normalize().scale(Math.min(1.1, d.length())));
            }
            holdPlayer(p);
        } else {
            faceTo(boss.position());
            holdPlayer(p);
            squeezeTicks++;
            if (squeezeTicks % 10 == 0) {
                boss.bossHit(p, c.graspDamage.get().floatValue(), true);
                BossVfx.get().burst(sl, p.position().add(0, 1, 0), 8, 0.7f, 1, 0.2f);
            }
            if (squeezeTicks >= c.graspDuration.get()) {
                // ปล่อย: เหวี่ยงผู้เล่นออกห่าง
                Vec3 out = new Vec3(p.getX() - boss.getX(), 0, p.getZ() - boss.getZ());
                out = out.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : out.normalize();
                p.setDeltaMovement(out.x * 1.6, 0.7, out.z * 1.6);
                p.hurtMarked = true;
                destroyArm();
            }
        }
    }

    private void holdPlayer(ServerPlayer p) {
        Vec3 hold = position().add(0, -1.3, 0);
        p.setDeltaMovement(hold.subtract(p.position()).scale(0.5));
        p.hurtMarked = true;
        p.fallDistance = 0;
    }

    /** Severed Hands: ไล่โจมตีผู้เล่นที่ใกล้ที่สุด */
    private void tickMinion(ServerLevel sl, KesshuraEntity boss) {
        ServerPlayer best = null;
        double bd = 90 * 90;
        for (ServerPlayer p : sl.players()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            double d = p.distanceToSqr(this);
            if (d < bd) {
                bd = d;
                best = p;
            }
        }
        double bob = Math.sin(age * 0.2) * 0.04;
        if (best == null) {
            Vec3 d = boss.position().add(0, 6, 0).subtract(position());
            if (d.length() > 8) moveBy(d.normalize().scale(0.5));
            return;
        }
        Vec3 goal = best.position().add(0, 1.0, 0);
        Vec3 d = goal.subtract(position());
        double dist = d.length();
        if (dist > 3.2) {
            moveBy(d.normalize().scale(Math.min(0.6, dist - 3.0)).add(0, bob, 0));
        } else {
            faceTo(goal);
            if (attackCd <= 0) {
                attackCd = 25;
                boss.bossHit(best, KConfig.COMMON.handDamage.get().floatValue(), false);
                Vec3 push = d.normalize();
                best.setDeltaMovement(push.x * 0.8, 0.4, push.z * 0.8);
                best.hurtMarked = true;
                BossVfx.get().burst(sl, best.position().add(0, 1, 0), 10, 0.6f, 1, 0.2f);
            }
        }
    }

    private void tickPillar(ServerLevel sl) {
        if (age % 20 == 0) {
            BossVfx.get().burst(sl, position().add(0, 8, 0), 6, 1.0f, 0, 0.2f);
        }
        setDeltaMovement(Vec3.ZERO);
    }

    // ---------------- คุณสมบัติทั่วไป ----------------
    @Override public void travel(Vec3 v) { }
    @Override public boolean isPushable() { return false; }
    @Override public void push(Entity e) { }
    @Override public void push(double x, double y, double z) { }
    @Override public void knockback(double s, double x, double z) { }
    @Override public boolean canBeAffected(MobEffectInstance e) { return false; }
    @Override public boolean addEffect(MobEffectInstance e, Entity source) { return false; }
    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override public void checkDespawn() { }
    @Override public boolean canBeLeashed(Player p) { return false; }
    @Override public boolean fireImmune() { return true; }
    @Override public boolean isOnFire() { return false; }
    @Override public boolean canBreatheUnderwater() { return true; }
    @Override public boolean isPushedByFluid() { return false; }

    /** ไม่บันทึกลงโลก (กันแขน/เสาค้างโดยไม่มีบอส) */
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(3.0, 2.0, 3.0);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
    }

    // ---------------- GeckoLib ----------------
    private static final RawAnimation ARM_IDLE = RawAnimation.begin().thenLoop("animation.blood_arm.idle");
    private static final RawAnimation ARM_SQUEEZE = RawAnimation.begin().thenLoop("animation.blood_arm.squeeze");
    private static final RawAnimation PILLAR_IDLE = RawAnimation.begin().thenLoop("animation.blood_pillar.idle");

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 3, this::predicate));
    }

    private PlayState predicate(AnimationState<BloodArmEntity> state) {
        if (getMode() == MODE_PILLAR) return state.setAndContinue(PILLAR_IDLE);
        return state.setAndContinue(getArmState() == 2 ? ARM_SQUEEZE : ARM_IDLE);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
