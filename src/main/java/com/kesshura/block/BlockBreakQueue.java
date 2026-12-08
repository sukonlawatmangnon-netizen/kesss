package com.kesshura.block;

import com.kesshura.config.KConfig;
import com.kesshura.registry.ModRegistry;
import com.kesshura.vfx.BossVfx;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * คิวทำลายบล็อกที่ปลอดภัยต่อประสิทธิภาพ
 * - สกิลเรียก queueXxx เพื่อ "ใส่คิว" (เรียงตามระยะ ทำให้หลุมค่อยๆ ขยาย) ไม่ได้ทำลายทันที
 * - ทุก tick ทำลายได้ไม่เกิน blocksPerTick (ค่าเริ่มต้น 200)
 * - เคารพ mobGriefing, ตัวเปิด/ปิดใน config, blacklist ผ่านแท็ก kesshura:boss_unbreakable
 * - ไม่ใช้ break particle ของ vanilla (ใช้ setBlock โดยตรง) แต่ส่ง particle เลือดกำหนดเองแทน
 */
public final class BlockBreakQueue {
    private BlockBreakQueue() {}

    private record Entry(long pos, double order) {}

    private static final Map<ResourceKey<Level>, ArrayDeque<Long>> QUEUES = new HashMap<>();

    /** อนุญาตให้ทำลายบล็อกในมิตินี้หรือไม่ */
    public static boolean allowed(ServerLevel level) {
        var c = KConfig.COMMON;
        if (!c.blockBreakEnabled.get()) return false;
        return !c.respectMobGriefing.get() || level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING);
    }

    /** หลุมทรงกลมขอบหยัก */
    public static void queueSphere(ServerLevel level, Vec3 center, double radius) {
        if (!allowed(level) || radius <= 0) return;
        List<Entry> list = new ArrayList<>();
        addSphere(level, center, radius, 0, list, null);
        enqueue(level, list);
    }

    /** อุโมงค์จากจุด from ไป to (ทรงกระบอกกลมรัศมี radius) */
    public static void queueTunnel(ServerLevel level, Vec3 from, Vec3 to, double radius) {
        if (!allowed(level) || radius <= 0) return;
        Vec3 d = to.subtract(from);
        double len = d.length();
        if (len < 1.0E-4) return;
        Vec3 step = d.scale(1.0 / len);
        List<Entry> list = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (double s = 0; s <= len; s += Math.max(1.0, radius * 0.5)) {
            addSphere(level, from.add(step.scale(s)), radius, s, list, seen);
        }
        enqueue(level, list);
    }

    /** ร่องยาว: เจาะลงจากผิวพื้นตามแนว dir ยาว length กว้าง halfWidth*2 ลึก depth */
    public static void queueGroove(ServerLevel level, Vec3 from, Vec3 dir, double length, double halfWidth, int depth) {
        if (!allowed(level) || depth <= 0) return;
        Vec3 d = new Vec3(dir.x, 0, dir.z);
        if (d.lengthSqr() < 1.0E-6) return;
        d = d.normalize();
        Vec3 perp = new Vec3(-d.z, 0, d.x);
        List<Entry> list = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        RandomSource rnd = level.getRandom();
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (double s = 0; s <= length; s += 1.0) {
            for (double w = -halfWidth; w <= halfWidth; w += 1.0) {
                double x = from.x + d.x * s + perp.x * w;
                double z = from.z + d.z * s + perp.z * w;
                int bx = Mth.floor(x);
                int bz = Mth.floor(z);
                int top = findSurface(level, bx, bz, Mth.floor(from.y) + 8, Mth.floor(from.y) - 16, mp);
                if (top == Integer.MIN_VALUE) continue;
                double f = 1.0 - Math.pow(Math.abs(w) / (halfWidth + 0.01), 2.0);
                int dep = Math.max(1, (int) Math.round(depth * f + rnd.nextDouble() * 0.8));
                for (int i = 0; i < dep; i++) {
                    long key = BlockPos.asLong(bx, top - i, bz);
                    if (seen.add(key)) list.add(new Entry(key, s + i * 0.1));
                }
            }
        }
        enqueue(level, list);
    }

    private static int findSurface(ServerLevel level, int x, int z, int yTop, int yBottom, BlockPos.MutableBlockPos mp) {
        for (int y = yTop; y >= Math.max(yBottom, level.getMinBuildHeight()); y--) {
            mp.set(x, y, z);
            if (!level.hasChunkAt(mp)) return Integer.MIN_VALUE;
            if (!level.getBlockState(mp).isAir()) return y;
        }
        return Integer.MIN_VALUE;
    }

    private static void addSphere(ServerLevel level, Vec3 c, double r, double order, List<Entry> out, Set<Long> seen) {
        int ri = (int) Math.ceil(r);
        RandomSource rnd = level.getRandom();
        int cx = Mth.floor(c.x);
        int cy = Mth.floor(c.y);
        int cz = Mth.floor(c.z);
        for (int dx = -ri; dx <= ri; dx++) {
            for (int dy = -ri; dy <= ri; dy++) {
                for (int dz = -ri; dz <= ri; dz++) {
                    double d2 = dx * dx + dy * dy + dz * dz;
                    double lim = r * r * (0.82 + 0.3 * rnd.nextDouble());
                    if (d2 > lim) continue;
                    long key = BlockPos.asLong(cx + dx, cy + dy, cz + dz);
                    if (seen != null && !seen.add(key)) continue;
                    out.add(new Entry(key, order + Math.sqrt(d2)));
                }
            }
        }
    }

    private static void enqueue(ServerLevel level, List<Entry> list) {
        list.sort((a, b) -> Double.compare(a.order, b.order));
        ArrayDeque<Long> q = QUEUES.computeIfAbsent(level.dimension(), k -> new ArrayDeque<>());
        int cap = KConfig.COMMON.maxQueue.get();
        for (Entry e : list) {
            if (q.size() >= cap) break; // กัน memory พอง
            q.add(e.pos);
        }
    }

    public static int pending(ServerLevel level) {
        ArrayDeque<Long> q = QUEUES.get(level.dimension());
        return q == null ? 0 : q.size();
    }

    public static void clear(ServerLevel level) {
        QUEUES.remove(level.dimension());
    }

    public static void clearAll() {
        QUEUES.clear();
    }

    /** เรียกทุก tick (ท้าย tick ของเซิร์ฟเวอร์) */
    public static void tick(MinecraftServer server) {
        if (QUEUES.isEmpty()) return;
        int perTick = KConfig.COMMON.blocksPerTick.get();
        boolean drops = KConfig.COMMON.dropBlocks.get();
        boolean breakBe = KConfig.COMMON.breakBlockEntities.get();
        for (ServerLevel level : server.getAllLevels()) {
            ArrayDeque<Long> q = QUEUES.get(level.dimension());
            if (q == null || q.isEmpty()) continue;
            int budget = perTick;
            int burstBudget = 10;
            int counter = 0;
            BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
            while (budget > 0 && !q.isEmpty()) {
                long key = q.poll();
                mp.set(BlockPos.getX(key), BlockPos.getY(key), BlockPos.getZ(key));
                if (!level.hasChunkAt(mp) || !level.isInWorldBounds(mp)) continue;
                BlockState st = level.getBlockState(mp);
                if (st.isAir()) continue;
                if (st.is(ModRegistry.BOSS_UNBREAKABLE)) continue;
                if (st.getDestroySpeed(level, mp) < 0) continue; // เช่น bedrock
                BlockEntity be = level.getBlockEntity(mp);
                if (be != null && !breakBe) continue;
                budget--;
                if (drops) {
                    Block.dropResources(st, level, mp, be);
                }
                level.setBlock(mp, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                // particle เลือดกำหนดเองแทน break particle ของ vanilla (สุ่มตัวอย่าง เพื่อไม่ให้ส่ง packet มากเกินไป)
                if ((++counter & 7) == 0 && burstBudget > 0) {
                    burstBudget--;
                    BossVfx.get().burst(level, Vec3.atCenterOf(mp), 3, 0.7f, 1, 0.12f);
                }
            }
        }
    }
}
