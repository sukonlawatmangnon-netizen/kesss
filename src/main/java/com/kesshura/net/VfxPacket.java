package com.kesshura.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Packet เอฟเฟกต์ใบเดียวสำหรับทุกชนิด (ดู Kind) เซิร์ฟเวอร์ส่งเฉพาะผู้เล่นในระยะผ่าน PacketDistributor.NEAR
 * ความหมายของ a,b,c,d ขึ้นกับชนิด (ระบุไว้ที่แต่ละค่าใน Kind)
 */
public class VfxPacket {

    /** ชนิดเอฟเฟกต์ */
    public static final class Kind {
        /** วงเวท/telegraph บนพื้น: a=รัศมี */
        public static final int RUNE = 0;
        /** วงแหวนคลื่นกระแทก: a=รัศมีสูงสุด */
        public static final int RING = 1;
        /** แถบ telegraph: (x,y,z)=จุดเริ่ม, (a,b,c)=เวกเตอร์ไปจุดจบ, d=ความกว้าง */
        public static final int LINE = 2;
        /** รอยฟันพระจันทร์เลือด: a=yaw(องศา), b=ระยะกวาด, c=ความกว้างรอยฟัน */
        public static final int SLASH = 3;
        /** หนามเลือด: a=ความสูง, b=รัศมีฐาน */
        public static final int SPIKE = 4;
        /** อุกกาบาต: (x,y,z)=จุดตก, a=ความสูงจุดเริ่ม, b=รัศมี */
        public static final int METEOR = 5;
        /** คลื่น: (x,y,z)=จุดเริ่ม, (a,b)=ความเร็ว x,z ต่อ tick, c=ครึ่งความกว้าง, d=ความสูง */
        public static final int WAVE = 6;
        /** รอยพื้น: a=รัศมี, b=ชนิด (0=รอยเลือด, 1=ทะเลเลือด) */
        public static final int DECAL = 7;
        /** ระเบิด particle: a=จำนวน, b=ความกระจาย, c=ชนิด (0 ประกาย,1 ลูกบาศก์,2 ควัน), d=ความเร็วขึ้น */
        public static final int BURST = 8;
        /** หน้าจอสั่น: a=ความแรง, b=ระยะ, life=ระยะเวลา */
        public static final int SHAKE = 9;
        /** หน้าจอมืด/vignette ตอน Roar: life=ระยะเวลา */
        public static final int ROAR_FX = 10;
        /** หมัดเลือด: (x,y,z)=จุดเริ่ม, (a,b,c)=ความเร็วต่อ tick */
        public static final int FIST = 11;
        /** แฟลชขาว/แดงตอน Rebirth: life=ระยะเวลา */
        public static final int FLASH = 12;

        private Kind() {}
    }

    public final int kind;
    public final double x, y, z;
    public final float a, b, c, d;
    public final int life;
    public final int color;

    public VfxPacket(int kind, double x, double y, double z, float a, float b, float c, float d, int life, int color) {
        this.kind = kind;
        this.x = x;
        this.y = y;
        this.z = z;
        this.a = a;
        this.b = b;
        this.c = c;
        this.d = d;
        this.life = life;
        this.color = color;
    }

    public static void encode(VfxPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.kind);
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
        buf.writeFloat(p.a);
        buf.writeFloat(p.b);
        buf.writeFloat(p.c);
        buf.writeFloat(p.d);
        buf.writeVarInt(p.life);
        buf.writeInt(p.color);
    }

    public static VfxPacket decode(FriendlyByteBuf buf) {
        return new VfxPacket(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readInt());
    }

    public static void handle(VfxPacket p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        // ทำงานฝั่งไคลเอนต์เท่านั้น (ไม่โหลดคลาสไคลเอนต์บน dedicated server)
        c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.kesshura.client.ClientVfx.handle(p)));
        c.setPacketHandled(true);
    }
}
