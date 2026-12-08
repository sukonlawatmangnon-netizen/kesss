package com.kesshura.net;

import com.kesshura.KesshuraMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** SimpleChannel ของม็อด: ส่งเอฟเฟกต์จากเซิร์ฟเวอร์ไปยังผู้เล่นในระยะเท่านั้น */
public final class KNet {
    private static final String PROTOCOL = "1";
    public static SimpleChannel CHANNEL;

    private KNet() {}

    public static void register() {
        CHANNEL = NetworkRegistry.newSimpleChannel(
                new ResourceLocation(KesshuraMod.MOD_ID, "main"),
                () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
        CHANNEL.registerMessage(0, VfxPacket.class, VfxPacket::encode, VfxPacket::decode, VfxPacket::handle);
    }

    /** ส่ง packet ให้ผู้เล่นที่อยู่ในรัศมี range ของตำแหน่ง pos ในมิติเดียวกัน */
    public static void sendNear(ServerLevel level, Vec3 pos, double range, VfxPacket packet) {
        if (CHANNEL == null) return;
        CHANNEL.send(PacketDistributor.NEAR.with(
                () -> new PacketDistributor.TargetPoint(pos.x, pos.y, pos.z, range, level.dimension())), packet);
    }
}
