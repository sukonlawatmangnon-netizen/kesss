import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPOutputStream;

/**
 * เครื่องมือสร้าง asset ของม็อด Kesshura (รันโดย Gradle task generateAssets ก่อน processResources)
 *   java tools/AssetGenerator.java <โฟลเดอร์ผลลัพธ์>
 * สร้าง:
 *   - geo/*.geo.json  (โมเดล GeckoLib: บอส, แขนเลือด, เสาเลือด) โดยจัด UV อัตโนมัติ
 *   - animations/*.animation.json (อนิเมชันทุกสกิล + keyframe เสียง/particle)
 *   - textures/entity/*.png และ *_glowmask.png (ตา/เส้นเลือดเรืองแสง)
 *   - textures/vfx/*.png (วงเวท วงแหวน รอยฟัน หนาม อุกกาบาต คลื่น ฯลฯ)
 *   - textures/particle/*.png, textures/item/blood_bead.png
 *   - data/kesshura/structures/empty.nbt (template ว่างสำหรับ GameTest)
 * ใช้ Java ล้วน (javax.imageio) ไม่มี dependency ภายนอก
 */
public class AssetGenerator {
    static Path out;

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("usage: AssetGenerator <outdir>");
            System.exit(1);
        }
        out = Paths.get(args[0]);
        bossAssets();
        armAssets();
        pillarAssets();
        vfxTextures();
        particleTextures();
        itemTexture();
        structure();
        System.out.println("AssetGenerator: เสร็จสิ้น -> " + out.toAbsolutePath());
    }

    // ================================================================
    //  ตัวช่วยทั่วไป
    // ================================================================
    static int clamp(int v) { return Math.max(0, Math.min(255, v)); }

    static int argb(int r, int g, int b, int a) {
        return (clamp(a) << 24) | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    static int lerpC(int c1, int c2, double t) {
        t = Math.max(0, Math.min(1, t));
        int a = (int) (((c1 >>> 24) & 255) * (1 - t) + ((c2 >>> 24) & 255) * t);
        int r = (int) (((c1 >> 16) & 255) * (1 - t) + ((c2 >> 16) & 255) * t);
        int g = (int) (((c1 >> 8) & 255) * (1 - t) + ((c2 >> 8) & 255) * t);
        int b = (int) ((c1 & 255) * (1 - t) + (c2 & 255) * t);
        return argb(r, g, b, a);
    }

    static double sstep(double e0, double e1, double x) {
        double t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0)));
        return t * t * (3 - 2 * t);
    }

    static double clamp01(double v) { return Math.max(0, Math.min(1, v)); }

    static double hash(int x, int y, int s) {
        int h = x * 374761393 + y * 668265263 + s * 1442695041;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xFFFFFF) / 16777216.0;
    }

    static double vnoise(double x, double y, int s) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        double fx = x - x0, fy = y - y0;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        double a = hash(x0, y0, s), b = hash(x0 + 1, y0, s), c = hash(x0, y0 + 1, s), d = hash(x0 + 1, y0 + 1, s);
        return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy;
    }

    static double fbm(double x, double y, int s) {
        double sum = 0, amp = 0.5, f = 1;
        for (int i = 0; i < 4; i++) {
            sum += amp * vnoise(x * f, y * f, s + i * 17);
            amp *= 0.5;
            f *= 2;
        }
        return sum;
    }

    interface PixelFn { int at(int x, int y, int w, int h); }

    static BufferedImage gen(int w, int h, PixelFn f) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                img.setRGB(x, y, f.at(x, y, w, h));
            }
        }
        return img;
    }

    static void save(BufferedImage img, String rel) throws IOException {
        Path p = out.resolve("assets/kesshura/" + rel);
        Files.createDirectories(p.getParent());
        ImageIO.write(img, "png", p.toFile());
    }

    static void write(String rel, String content) throws IOException {
        Path p = out.resolve(rel);
        Files.createDirectories(p.getParent());
        Files.write(p, content.getBytes(StandardCharsets.UTF_8));
    }

    static String fmt(double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1.0E9) return Long.toString((long) v);
        return String.format(Locale.ROOT, "%.3f", v);
    }

    static double r3(double v) { return Math.round(v * 1000.0) / 1000.0; }

    static double distSeg(double px, double py, double ax, double ay, double bx, double by) {
        double dx = bx - ax, dy = by - ay;
        double l2 = dx * dx + dy * dy;
        double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / l2));
        return Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
    }

    // ================================================================
    //  โมเดล: ลูกบาศก์ + จัด UV อัตโนมัติ (box UV) + ระบายสี
    // ================================================================
    static class Cube {
        String bone, mat, tag;
        float ox, oy, oz;
        int sx, sy, sz, u, v;
    }

    static class Geo {
        String id;
        int tw;
        int th;
        LinkedHashMap<String, float[]> pivots = new LinkedHashMap<>();
        Map<String, String> parents = new LinkedHashMap<>();
        List<Cube> cubes = new ArrayList<>();
        double vbw = 10, vbh = 16, vbo = 7;

        Geo(String id, int tw) { this.id = id; this.tw = tw; }

        void bone(String n, String parent, float x, float y, float z) {
            pivots.put(n, new float[]{x, y, z});
            parents.put(n, parent);
        }

        void cube(String bone, String mat, String tag, float ox, float oy, float oz, int sx, int sy, int sz) {
            Cube c = new Cube();
            c.bone = bone; c.mat = mat; c.tag = tag;
            c.ox = ox; c.oy = oy; c.oz = oz; c.sx = sx; c.sy = sy; c.sz = sz;
            cubes.add(c);
        }

        void cube(String bone, String mat, float ox, float oy, float oz, int sx, int sy, int sz) {
            cube(bone, mat, null, ox, oy, oz, sx, sy, sz);
        }

        /** จัดวาง UV แบบ shelf packing */
        void pack() {
            List<Cube> sorted = new ArrayList<>(cubes);
            sorted.sort((a, b) -> Integer.compare(b.sy + b.sz, a.sy + a.sz));
            int x = 0, y = 0, rowH = 0;
            for (Cube c : sorted) {
                int w = 2 * (c.sx + c.sz), h = c.sy + c.sz;
                if (x + w > tw) { x = 0; y += rowH; rowH = 0; }
                c.u = x; c.v = y;
                x += w;
                rowH = Math.max(rowH, h);
            }
            int need = y + rowH;
            int p = 16;
            while (p < need) p *= 2;
            th = p;
        }

        String geoJson() {
            StringBuilder sb = new StringBuilder();
            sb.append("{\"format_version\":\"1.12.0\",\"minecraft:geometry\":[{\"description\":{");
            sb.append("\"identifier\":\"geometry.").append(id).append("\",\"texture_width\":").append(tw)
                    .append(",\"texture_height\":").append(th)
                    .append(",\"visible_bounds_width\":").append(fmt(vbw))
                    .append(",\"visible_bounds_height\":").append(fmt(vbh))
                    .append(",\"visible_bounds_offset\":[0,").append(fmt(vbo)).append(",0]},\"bones\":[");
            boolean firstBone = true;
            for (String name : pivots.keySet()) {
                if (!firstBone) sb.append(',');
                firstBone = false;
                float[] pv = pivots.get(name);
                sb.append("{\"name\":\"").append(name).append('"');
                if (parents.get(name) != null) sb.append(",\"parent\":\"").append(parents.get(name)).append('"');
                sb.append(",\"pivot\":[").append(fmt(pv[0])).append(',').append(fmt(pv[1])).append(',').append(fmt(pv[2])).append(']');
                List<Cube> mine = new ArrayList<>();
                for (Cube c : cubes) if (c.bone.equals(name)) mine.add(c);
                if (!mine.isEmpty()) {
                    sb.append(",\"cubes\":[");
                    for (int i = 0; i < mine.size(); i++) {
                        Cube c = mine.get(i);
                        if (i > 0) sb.append(',');
                        sb.append("{\"origin\":[").append(fmt(c.ox)).append(',').append(fmt(c.oy)).append(',').append(fmt(c.oz))
                                .append("],\"size\":[").append(c.sx).append(',').append(c.sy).append(',').append(c.sz)
                                .append("],\"uv\":[").append(c.u).append(',').append(c.v).append("]}");
                    }
                    sb.append(']');
                }
                sb.append('}');
            }
            sb.append("]}]}");
            return sb.toString();
        }

        /** ระบายสีทุกหน้าตามวัสดุ; variant 1 = awakened (ตาแรง เส้นเลือดสว่าง) */
        void paint(BufferedImage tex, BufferedImage glow, int variant) {
            for (Cube c : cubes) {
                int u = c.u, v = c.v;
                // [x, y, w, h, ชื่อหน้า]
                Object[][] faces = {
                        {u + c.sz, v, c.sx, c.sz, "top"},
                        {u + c.sz + c.sx, v, c.sx, c.sz, "bottom"},
                        {u, v + c.sz, c.sz, c.sy, "west"},
                        {u + c.sz, v + c.sz, c.sx, c.sy, "north"},
                        {u + c.sz + c.sx, v + c.sz, c.sz, c.sy, "east"},
                        {u + 2 * c.sz + c.sx, v + c.sz, c.sx, c.sy, "south"}};
                for (Object[] f : faces) {
                    int fx = (Integer) f[0], fy = (Integer) f[1], fw = (Integer) f[2], fh = (Integer) f[3];
                    String face = (String) f[4];
                    for (int py = 0; py < fh; py++) {
                        for (int px = 0; px < fw; px++) {
                            int[] s = shade(c.mat, face, px, py, fw, fh, fx + px, fy + py, variant);
                            if (fx + px < tex.getWidth() && fy + py < tex.getHeight()) {
                                tex.setRGB(fx + px, fy + py, s[0]);
                                glow.setRGB(fx + px, fy + py, s[1]);
                            }
                        }
                    }
                }
                if ("head".equals(c.tag)) paintFace(tex, glow, c.u + c.sz, c.v + c.sz, c.sx, c.sy, variant);
            }
        }
    }

    /** ใบหน้า: ตาแดงเรืองแรง คิ้ว ปาก เขี้ยว และจุดกลางหน้าผาก */
    static void paintFace(BufferedImage tex, BufferedImage glow, int ox, int oy, int w, int h, int variant) {
        int thick = variant == 1 ? 3 : 2;
        for (int i = 0; i < 7; i++) {
            int py = 13 - i / 3;
            for (int side = 0; side < 2; side++) {
                int px = side == 0 ? 3 + i : w - 4 - i;
                for (int t = 0; t < thick; t++) {
                    put(tex, glow, ox + px, oy + py + t, argb(255, 40, 40, 255), argb(255, 90, 80, 255));
                }
                put(tex, null, ox + px, oy + py - 2, argb(20, 10, 14, 255), 0);
                put(tex, null, ox + px, oy + py - 3, argb(20, 10, 14, 255), 0);
                if (variant == 1) {
                    put(null, glow, ox + px, oy + py - 1, 0, argb(255, 20, 20, 140));
                    put(null, glow, ox + px, oy + py + thick, 0, argb(255, 20, 20, 140));
                }
            }
        }
        // ปากและเขี้ยว
        for (int x = 8; x < w - 8; x++) put(tex, null, ox + x, oy + 22, argb(30, 12, 16, 255), 0);
        for (int y = 22; y < 25; y++) {
            put(tex, null, ox + 9, oy + y, argb(245, 245, 235, 255), 0);
            put(tex, null, ox + w - 10, oy + y, argb(245, 245, 235, 255), 0);
        }
        // จุดกลางหน้าผาก (ตาที่สาม)
        int cx = w / 2;
        int[][] dot = {{0, 0}, {-1, 1}, {0, 1}, {1, 1}, {0, 2}};
        for (int[] d : dot) put(tex, glow, ox + cx + d[0], oy + 5 + d[1], argb(240, 190, 60, 255), argb(255, 60, 50, 255));
    }

    static void put(BufferedImage tex, BufferedImage glow, int x, int y, int tc, int gc) {
        if (tex != null && x >= 0 && y >= 0 && x < tex.getWidth() && y < tex.getHeight()) tex.setRGB(x, y, tc);
        if (glow != null && gc != 0 && x >= 0 && y >= 0 && x < glow.getWidth() && y < glow.getHeight()) glow.setRGB(x, y, gc);
    }

    /** ฟังก์ชันสีของแต่ละวัสดุ -> {สีพื้นผิว, สีเรืองแสง} */
    static int[] shade(String mat, String face, int lx, int ly, int fw, int fh, int gx, int gy, int variant) {
        int glow = 0;
        int col;
        switch (mat) {
            case "skin": {
                double n = vnoise(gx * 0.35, gy * 0.35, 3);
                col = argb((int) (128 + n * 26), (int) (130 + n * 24), (int) (142 + n * 26), 255);
                double v1 = Math.sin(gx * 0.5 + Math.sin(gy * 0.23) * 2.6);
                double v2 = Math.sin(gy * 0.43 + Math.sin(gx * 0.31 + 1.7) * 2.2);
                double th = variant == 1 ? 0.12 : 0.07;
                if ((Math.abs(v1) < th || Math.abs(v2) < th * 0.8) && hash(gx / 3, gy / 3, 9) > 0.15) {
                    col = argb(200, 28, 40, 255);
                    glow = argb(255, 45, 55, variant == 1 ? 255 : 190);
                }
                break;
            }
            case "robe_w": {
                double n = hash(gx, gy, 4) * 10;
                col = argb((int) (230 + n), (int) (230 + n), (int) (236 + n), 255);
                if (gx % 12 < 2) col = argb(24, 22, 30, 255);
                if (ly < 2 || ly >= fh - 2) col = argb(212, 170, 60, 255);
                break;
            }
            case "robe_b": {
                double n = hash(gx, gy, 5) * 8;
                col = argb((int) (28 + n), (int) (24 + n), (int) (34 + n), 255);
                if ((gx + gy) % 12 == 0 || ((gx - gy) % 12 + 12) % 12 == 0) col = argb(160, 126, 48, 255);
                if (ly == 0 || ly == fh - 1) col = argb(190, 150, 55, 255);
                break;
            }
            case "gold": {
                double t = (gy % 16) / 16.0;
                col = lerpC(argb(240, 198, 78, 255), argb(176, 130, 40, 255), t);
                col = lerpC(col, argb(255, 235, 150, 255), hash(gx, gy, 6) * 0.25);
                break;
            }
            case "hair": {
                double n = hash(gx, 0, 5);
                col = argb(240, 240, 250, 255);
                if (n > 0.78) col = argb(198, 204, 226, 255);
                if (hash(gx, gy, 8) > 0.93) col = argb(255, 255, 255, 255);
                break;
            }
            case "horn": {
                boolean band = ((gy / 5) % 2) == 0;
                col = band ? argb(228, 184, 66, 255) : argb(188, 138, 40, 255);
                col = lerpC(col, argb(255, 240, 170, 255), hash(gx, gy, 2) * 0.2);
                break;
            }
            case "blood": {
                double n = vnoise(gx * 0.4, gy * 0.4, 7);
                col = argb((int) (112 + n * 30), (int) (8 + n * 8), (int) (20 + n * 8), 255);
                double v1 = Math.sin(gx * 0.55 + Math.sin(gy * 0.27) * 2.4);
                double v2 = Math.sin(gy * 0.5 + Math.sin(gx * 0.35 + 0.8) * 2.0);
                if (Math.abs(v1) < 0.10 || Math.abs(v2) < 0.08) {
                    col = argb(238, 46, 62, 255);
                    glow = argb(255, 50, 60, 230);
                }
                if (gy % 20 < 2) {
                    col = argb(212, 170, 60, 255);
                    glow = 0;
                }
                break;
            }
            case "bead": {
                boolean red = ((gx / 2) % 2) == 0;
                col = red ? argb(176, 22, 34, 255) : argb(236, 226, 208, 255);
                if (red) glow = argb(255, 60, 60, 70);
                break;
            }
            case "core": {
                double n = vnoise(gx * 0.3, gy * 0.3, 11);
                col = argb((int) (200 + n * 40), (int) (18 + n * 30), (int) (30 + n * 20), 255);
                glow = argb(255, 70, 70, 255);
                if (gy % 8 < 1) glow = argb(255, 200, 150, 255);
                break;
            }
            case "obsidian": {
                double n = vnoise(gx * 0.5, gy * 0.5, 13);
                col = argb((int) (26 + n * 18), (int) (10 + n * 8), (int) (18 + n * 10), 255);
                double cr = Math.sin(gx * 0.7 + Math.sin(gy * 0.4) * 2.0) * Math.sin(gy * 0.3 + 1.1);
                if (Math.abs(cr) < 0.06) {
                    col = argb(236, 40, 50, 255);
                    glow = argb(255, 50, 50, 240);
                }
                break;
            }
            default:
                col = argb(255, 0, 255, 255);
        }
        return new int[]{col, glow};
    }

    static void saveEntity(Geo g, String texName, int variant, String geoName) throws IOException {
        BufferedImage tex = new BufferedImage(g.tw, g.th, BufferedImage.TYPE_INT_ARGB);
        BufferedImage glow = new BufferedImage(g.tw, g.th, BufferedImage.TYPE_INT_ARGB);
        g.paint(tex, glow, variant);
        save(tex, "textures/entity/" + texName + ".png");
        save(glow, "textures/entity/" + texName + "_glowmask.png");
        if (geoName != null) write("assets/kesshura/geo/" + geoName + ".geo.json", g.geoJson());
    }

    // ================================================================
    //  บอส
    // ================================================================
    static final String[] BA = {"ba_1", "ba_2", "ba_3", "ba_4"};
    static final String[] BAF = {"ba_1_f", "ba_2_f", "ba_3_f", "ba_4_f"};

    static void bossAssets() throws IOException {
        Geo g = new Geo("kesshura", 256);
        g.vbw = 12; g.vbh = 16; g.vbo = 8;
        g.bone("root", null, 0, 0, 0);
        g.bone("body", "root", 0, 66, 0);
        g.bone("skirt", "body", 0, 66, 0);
        g.bone("head", "body", 0, 128, 0);
        g.bone("hair", "head", 0, 148, 10);
        g.bone("horn_l", "head", -9, 152, 0);
        g.bone("horn_r", "head", 9, 152, 0);
        g.bone("beads", "body", 0, 126, 0);
        g.bone("arm_l", "body", -27, 122, 0);
        g.bone("arm_l_f", "arm_l", -27, 92, 0);
        g.bone("arm_r", "body", 27, 122, 0);
        g.bone("arm_r_f", "arm_r", 27, 92, 0);
        float[][] bp = {{-52, 150}, {52, 150}, {-46, 112}, {46, 112}};
        for (int i = 0; i < 4; i++) {
            g.bone(BA[i], "body", bp[i][0], bp[i][1], 0);
            g.bone(BAF[i], BA[i], bp[i][0], bp[i][1] - 34, 0);
        }
        // ลำตัว: เสื้อโอรีขาว, ฮาโอริดำปักทอง, โอบิทอง, ฮากามะดำ
        g.cube("body", "robe_w", -22, 70, -12, 44, 56, 24);
        g.cube("body", "robe_b", -26, 108, -14, 52, 20, 28);
        g.cube("body", "gold", -23, 64, -13, 46, 8, 26);
        g.cube("skirt", "robe_b", -30, 0, -20, 60, 66, 40);
        g.cube("skirt", "gold", -31, 0, -21, 62, 4, 42);
        // หัว ผมขาว เขาทอง
        g.cube("head", "skin", "head", -12, 128, -12, 24, 28, 24);
        g.cube("head", "hair", -13, 146, -13, 26, 14, 26);
        g.cube("hair", "hair", -11, 92, 9, 22, 58, 6);
        g.cube("horn_l", "horn", -12, 152, -3, 6, 10, 6);
        g.cube("horn_l", "horn", -14, 160, -2, 5, 10, 4);
        g.cube("horn_l", "horn", -16, 168, -1, 4, 10, 3);
        g.cube("horn_r", "horn", 6, 152, -3, 6, 10, 6);
        g.cube("horn_r", "horn", 9, 160, -2, 5, 10, 4);
        g.cube("horn_r", "horn", 12, 168, -1, 4, 10, 3);
        // ลูกปัดสวดมนต์
        for (int i = 0; i < 12; i++) {
            double a = Math.PI * 2 * i / 12;
            g.cube("beads", "bead", (float) (Math.cos(a) * 17 - 2), 118, (float) (Math.sin(a) * 17 - 2), 4, 4, 4);
        }
        g.cube("beads", "bead", -3, 106, -19, 6, 6, 6);
        // แขนปกติ (แขนเสื้อกว้าง)
        g.cube("arm_l", "robe_w", -33, 92, -8, 12, 30, 16);
        g.cube("arm_l_f", "robe_w", -34, 58, -8, 14, 34, 16);
        g.cube("arm_l_f", "skin", -31, 50, -6, 8, 8, 12);
        g.cube("arm_r", "robe_w", 21, 92, -8, 12, 30, 16);
        g.cube("arm_r_f", "robe_w", 20, 58, -8, 14, 34, 16);
        g.cube("arm_r_f", "skin", 23, 50, -6, 8, 8, 12);
        // แขนเลือด 4 ข้าง
        for (int i = 0; i < 4; i++) {
            float px = bp[i][0], py = bp[i][1];
            g.cube(BA[i], "blood", px - 6, py - 34, -6, 12, 34, 12);
            g.cube(BAF[i], "blood", px - 5, py - 66, -5, 10, 32, 10);
            g.cube(BAF[i], "gold", px - 6, py - 40, -6, 12, 3, 12);
            g.cube(BAF[i], "blood", px - 7, py - 80, -7, 14, 14, 14);
            for (int k = 0; k < 4; k++) {
                g.cube(BAF[i], "blood", px - 7 + k * 4, py - 89, -7 + (k % 2), 3, 9, 3);
            }
        }
        g.pack();
        saveEntity(g, "kesshura", 0, "kesshura");
        saveEntity(g, "kesshura_awakened", 1, null);
        write("assets/kesshura/animations/kesshura.animation.json", animFile("kesshura", bossAnims()));
    }

    // ================================================================
    //  แขนเลือด (Grasp / Severed Hands)
    // ================================================================
    static void armAssets() throws IOException {
        Geo g = new Geo("blood_arm", 128);
        g.vbw = 4; g.vbh = 4; g.vbo = 1.5;
        g.bone("root", null, 0, 0, 0);
        g.bone("arm", "root", 0, 21, 0);
        g.bone("fore", "arm", 0, 21, 0);
        g.bone("hand", "fore", 0, 21, -34);
        g.bone("fingers", "hand", 0, 21, -48);
        g.cube("arm", "blood", -7, 14, 0, 14, 14, 34);
        g.cube("arm", "gold", -8, 13, 10, 16, 16, 3);
        g.cube("fore", "blood", -6, 15, -34, 12, 12, 34);
        g.cube("fore", "gold", -7, 14, -12, 14, 14, 3);
        g.cube("hand", "blood", -8, 10, -48, 16, 22, 14);
        for (int k = 0; k < 4; k++) {
            g.cube("fingers", "blood", -8 + k * 4, 12 + (k % 2) * 2, -62, 4, 4, 14);
        }
        g.cube("fingers", "blood", -12, 16, -56, 4, 4, 8);
        g.pack();
        saveEntity(g, "blood_arm", 0, "blood_arm");

        List<Anim> L = new ArrayList<>();
        Anim idle = new Anim("blood_arm.idle", 2.0, "true");
        idle.wave("root", "position", 1, 1.2, 1, 0).wave("fore", "rotation", 0, 4, 1, 0)
                .wave("fingers", "rotation", 0, 10, 2, 0).wave("arm", "rotation", 1, 3, 1, 1.0);
        L.add(idle);
        Anim sq = new Anim("blood_arm.squeeze", 1.0, "true");
        sq.wave("fingers", "rotation", 0, 6, 2, 0).wave("hand", "rotation", 2, 3, 2, 0)
                .wave("root", "position", 0, 1.0, 4, 0);
        for (int i = 0; i <= 8; i++) {
            double t = i / 8.0;
            sq.axAdd("fingers", "rotation", t, 0, -60);
        }
        L.add(sq);
        write("assets/kesshura/animations/blood_arm.animation.json", animFile("blood_arm", L));
    }

    // ================================================================
    //  เสาเลือด (Crimson Domain)
    // ================================================================
    static void pillarAssets() throws IOException {
        Geo g = new Geo("blood_pillar", 128);
        g.vbw = 4; g.vbh = 12; g.vbo = 5;
        g.bone("root", null, 0, 0, 0);
        g.bone("orb", "root", 0, 150, 0);
        g.cube("root", "obsidian", -12, 0, -12, 24, 8, 24);
        g.cube("root", "obsidian", -8, 8, -8, 16, 120, 16);
        g.cube("root", "core", -9, 50, -9, 18, 30, 18);
        g.cube("root", "gold", -10, 128, -10, 20, 8, 20);
        g.cube("root", "gold", -11, 20, -11, 22, 4, 22);
        g.cube("orb", "core", -8, 142, -8, 16, 16, 16);
        g.pack();
        saveEntity(g, "blood_pillar", 0, "blood_pillar");
        Anim idle = new Anim("blood_pillar.idle", 4.0, "true");
        for (int i = 0; i <= 4; i++) idle.r("orb", i, 0, i * 90, 0);
        idle.wave("orb", "position", 1, 3, 2, 0);
        List<Anim> L = new ArrayList<>();
        L.add(idle);
        write("assets/kesshura/animations/blood_pillar.animation.json", animFile("blood_pillar", L));
    }

    // ================================================================
    //  อนิเมชัน
    // ================================================================
    static class Anim {
        String name;
        double len;
        String loop;
        Map<String, TreeMap<Double, double[]>> rot = new LinkedHashMap<>();
        Map<String, TreeMap<Double, double[]>> pos = new LinkedHashMap<>();
        TreeMap<Double, String> sounds = new TreeMap<>();
        TreeMap<Double, String> timeline = new TreeMap<>();

        Anim(String name, double len, String loop) { this.name = name; this.len = len; this.loop = loop; }

        private double[] slot(Map<String, TreeMap<Double, double[]>> m, String bone, double t) {
            return m.computeIfAbsent(bone, k -> new TreeMap<>()).computeIfAbsent(r3(t), k -> new double[3]);
        }

        Anim r(String bone, double t, double x, double y, double z) {
            double[] v = slot(rot, bone, t);
            v[0] = x; v[1] = y; v[2] = z;
            return this;
        }

        Anim p(String bone, double t, double x, double y, double z) {
            double[] v = slot(pos, bone, t);
            v[0] = x; v[1] = y; v[2] = z;
            return this;
        }

        /** ตั้งค่าเฉพาะแกนเดียวที่เวลา t (ใช้ซ้อนทับคลื่น) */
        Anim axAdd(String bone, String type, double t, int axis, double value) {
            double[] v = slot(type.equals("rotation") ? rot : pos, bone, t * len);
            v[axis] = value;
            return this;
        }

        /** คลื่น sin ตลอดความยาว (periods ต้องเป็นจำนวนเต็มเพื่อให้ลูปต่อเนื่อง) */
        Anim wave(String bone, String type, int axis, double amp, int periods, double phase) {
            Map<String, TreeMap<Double, double[]>> m = type.equals("rotation") ? rot : pos;
            for (int i = 0; i <= 16; i++) {
                double t = len * i / 16.0;
                double[] v = slot(m, bone, t);
                v[axis] += amp * Math.sin(2 * Math.PI * periods * i / 16.0 + phase);
            }
            return this;
        }

        Anim snd(double t, String ev, double vol, double pitch) {
            sounds.put(r3(t), "kesshura:" + ev + "|" + fmt(vol) + "|" + fmt(pitch));
            return this;
        }

        Anim tl(double t, String instruction) {
            timeline.put(r3(t), instruction);
            return this;
        }

        private void normalize(Map<String, TreeMap<Double, double[]>> m) {
            for (TreeMap<Double, double[]> tm : m.values()) {
                if (!tm.containsKey(0.0)) tm.put(0.0, new double[3]);
                if (!loop.equals("true") && !loop.equals("hold_on_last_frame") && !tm.containsKey(r3(len))) {
                    tm.put(r3(len), new double[3]);
                }
            }
        }

        String json() {
            normalize(rot);
            normalize(pos);
            StringBuilder sb = new StringBuilder();
            sb.append("\"animation.").append(name.contains(".") ? name : "kesshura." + name).append("\":{");
            sb.append("\"loop\":").append(loop.equals("true") ? "true" : loop.equals("false") ? "false" : "\"" + loop + "\"");
            sb.append(",\"animation_length\":").append(fmt(len));
            sb.append(",\"bones\":{");
            List<String> bones = new ArrayList<>(rot.keySet());
            for (String b : pos.keySet()) if (!bones.contains(b)) bones.add(b);
            boolean fb = true;
            for (String b : bones) {
                if (!fb) sb.append(',');
                fb = false;
                sb.append('"').append(b).append("\":{");
                boolean ft = true;
                if (rot.containsKey(b)) {
                    sb.append("\"rotation\":").append(keys(rot.get(b)));
                    ft = false;
                }
                if (pos.containsKey(b)) {
                    if (!ft) sb.append(',');
                    sb.append("\"position\":").append(keys(pos.get(b)));
                }
                sb.append('}');
            }
            sb.append('}');
            if (!sounds.isEmpty()) {
                sb.append(",\"sound_effects\":{");
                boolean f = true;
                for (Map.Entry<Double, String> e : sounds.entrySet()) {
                    if (!f) sb.append(',');
                    f = false;
                    sb.append('"').append(e.getKey()).append("\":{\"effect\":\"").append(e.getValue()).append("\"}");
                }
                sb.append('}');
            }
            if (!timeline.isEmpty()) {
                sb.append(",\"timeline\":{");
                boolean f = true;
                for (Map.Entry<Double, String> e : timeline.entrySet()) {
                    if (!f) sb.append(',');
                    f = false;
                    sb.append('"').append(e.getKey()).append("\":\"").append(e.getValue()).append('"');
                }
                sb.append('}');
            }
            sb.append('}');
            return sb.toString();
        }

        static String keys(TreeMap<Double, double[]> tm) {
            StringBuilder sb = new StringBuilder("{");
            boolean f = true;
            for (Map.Entry<Double, double[]> e : tm.entrySet()) {
                if (!f) sb.append(',');
                f = false;
                double[] v = e.getValue();
                sb.append('"').append(e.getKey()).append("\":[").append(fmt(v[0])).append(',').append(fmt(v[1])).append(',').append(fmt(v[2])).append(']');
            }
            return sb.append('}').toString();
        }
    }

    static String animFile(String id, List<Anim> list) {
        StringBuilder sb = new StringBuilder("{\"format_version\":\"1.8.0\",\"animations\":{");
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(list.get(i).json());
        }
        return sb.append("}}").toString();
    }

    static double out(int i) { return (i % 2 == 0) ? 1 : -1; }

    /** ตั้งท่าแขนเลือดทั้ง 4 ข้างพร้อมกัน: x = ยก/ทุบ, z = กางออก, fx = ข้อศอก */
    static void arms(Anim a, double t, double x, double z, double fx) {
        for (int i = 0; i < 4; i++) {
            a.r(BA[i], t, x, 0, z * out(i));
            a.r(BAF[i], t, fx, 0, 0);
        }
    }

    static void priest(Anim a, double t, double x, double z) {
        a.r("arm_l", t, x, 0, z).r("arm_r", t, x, 0, -z);
    }

    static List<Anim> bossAnims() {
        List<Anim> L = new ArrayList<>();

        // ---------- idle (ลอยเอื้อยเฉื่อย) ----------
        Anim idle = new Anim("idle", 4.0, "true");
        idle.wave("root", "position", 1, 1.5, 1, 0).wave("body", "rotation", 0, 1.2, 1, 0)
                .wave("head", "rotation", 0, 2.5, 1, 1.0).wave("hair", "rotation", 0, 3, 2, 0)
                .wave("skirt", "rotation", 0, 1.2, 2, 0.5).wave("beads", "rotation", 2, 2, 2, 0)
                .wave("arm_l", "rotation", 0, 2, 1, 0).wave("arm_r", "rotation", 0, 2, 1, 1.5);
        for (int i = 0; i < 4; i++) {
            idle.wave(BA[i], "rotation", 2, 4 * out(i), 1, i * 0.9).wave(BA[i], "rotation", 0, 5, 2, i)
                    .wave(BA[i], "position", 1, 2.5, 1, i * 1.3).wave(BAF[i], "rotation", 0, 8, 2, i + 1);
        }
        idle.tl(0.5, "arms;").tl(2.5, "arms;");
        L.add(idle);

        // ---------- walk ----------
        Anim walk = new Anim("walk", 2.0, "true");
        walk.wave("root", "position", 1, 2, 2, 0).wave("body", "rotation", 2, 2, 1, 0).wave("body", "rotation", 0, 2, 2, 0)
                .wave("skirt", "rotation", 0, 5, 2, 0).wave("head", "rotation", 2, 2, 1, 0).wave("hair", "rotation", 0, 6, 2, 0)
                .wave("arm_l", "rotation", 0, 6, 1, 0).wave("arm_r", "rotation", 0, 6, 1, Math.PI);
        for (int i = 0; i < 4; i++) {
            walk.wave(BA[i], "rotation", 0, 12, 1, (i == 0 || i == 3) ? 0 : Math.PI)
                    .wave(BA[i], "rotation", 2, 3 * out(i), 2, 0).wave(BAF[i], "rotation", 0, 6, 2, 0.5);
        }
        walk.tl(0.45, "dust;").tl(1.45, "dust;").snd(0.45, "kesshura.slam", 0.35, 1.4).snd(1.45, "kesshura.slam", 0.35, 1.4);
        L.add(walk);

        // ---------- Four-Arm Barrage (ทุบ 4 ครั้งที่ 1.5/1.9/2.3/2.7 วินาที = tick 30/38/46/54) ----------
        Anim bar = new Anim("barrage", 4.0, "false");
        arms(bar, 0, 0, 0, 0);
        arms(bar, 1.4, -150, 20, -25);
        arms(bar, 3.2, -40, 0, -10);
        arms(bar, 4.0, 0, 0, 0);
        double[] hitTimes = {1.5, 1.9, 2.3, 2.7};
        int[] order = {0, 2, 1, 3};
        for (int k = 0; k < 4; k++) {
            int i = order[k];
            double s = hitTimes[k];
            bar.r(BA[i], s - 0.1, -150, 0, 20 * out(i)).r(BA[i], s + 0.08, -10, 0, 6 * out(i)).r(BA[i], s + 0.35, -40, 0, 0);
            bar.r(BAF[i], s + 0.08, 12, 0, 0).r(BAF[i], s + 0.35, -10, 0, 0);
            bar.snd(s, "kesshura.slam", 1.0, 1.0).tl(s + 0.08, "slam;");
        }
        bar.r("body", 0, 0, 0, 0).r("body", 1.4, -8, 0, 0).r("body", 1.62, 8, 0, 0).r("body", 2.0, 2, 0, 0)
                .r("body", 2.42, 8, 0, 0).r("body", 2.8, 4, 0, 0).r("body", 3.3, 0, 0, 0);
        bar.r("head", 1.4, -10, 0, 0).r("head", 1.62, 8, 0, 0).r("head", 3.2, 0, 0, 0);
        priest(bar, 1.4, -100, 20);
        priest(bar, 1.62, -30, 5);
        bar.tl(1.0, "arms;").snd(0.1, "kesshura.telegraph", 1.0, 1.0);
        L.add(bar);

        // ---------- Crimson Grasp ----------
        Anim gr = new Anim("grasp", 3.5, "false");
        arms(gr, 0, 0, 0, 0);
        arms(gr, 1.0, -60, 10, -20);
        arms(gr, 2.5, -80, 0, -30);
        arms(gr, 3.5, 0, 0, 0);
        for (int i = 1; i < 4; i += 2) {
            gr.r(BA[i], 1.2, -70, 0, -10 * out(i)).r(BA[i], 1.5, -112, 0, 0).r(BA[i], 2.5, -100, 0, 0);
            gr.r(BAF[i], 1.5, -55, 0, 0).r(BAF[i], 2.5, -60, 0, 0);
        }
        gr.r("body", 1.0, -4, 0, 0).r("body", 1.5, 8, 0, 0).r("body", 2.5, 4, 0, 0).r("body", 3.5, 0, 0, 0);
        gr.snd(1.5, "kesshura.grasp", 1.0, 1.0).tl(1.5, "arms;");
        L.add(gr);

        // ---------- Crimson Spikes ----------
        Anim sp = new Anim("spikes", 5.0, "false");
        arms(sp, 0, 0, 0, 0);
        arms(sp, 0.8, -55, 15, -30);
        for (int k = 0; k < 6; k++) {
            double t = 1.25 + 0.5 * k;
            for (int i = 0; i < 4; i++) {
                sp.r(BA[i], t, ((k + i) % 2 == 0) ? -90 : -35, 0, 8 * out(i));
                sp.r(BAF[i], t, ((k + i) % 2 == 0) ? 10 : -25, 0, 0);
            }
            sp.r("body", t, (k % 2 == 0) ? 5 : -2, 0, 0).snd(t, "kesshura.spike", 0.8, 1.0).tl(t, "dust;");
        }
        arms(sp, 4.5, -40, 0, -10);
        arms(sp, 5.0, 0, 0, 0);
        sp.r("body", 0.8, -4, 0, 0).r("body", 4.5, 0, 0, 0).tl(0.8, "arms;");
        L.add(sp);

        // ---------- Asura Roar ----------
        Anim ro = new Anim("roar", 3.5, "false");
        ro.r("body", 0, 0, 0, 0).r("body", 1.2, -14, 0, 0).r("body", 1.5, 10, 0, 0).r("body", 3.0, 6, 0, 0).r("body", 3.5, 0, 0, 0);
        ro.r("head", 0, 0, 0, 0).r("head", 1.2, -28, 0, 0).r("head", 1.5, 12, 0, 0).r("head", 3.0, 8, 0, 0).r("head", 3.5, 0, 0, 0);
        arms(ro, 0, 0, 0, 0);
        arms(ro, 1.2, -40, 70, -10);
        arms(ro, 1.5, -20, 80, 0);
        for (int k = 0; k < 14; k++) {
            arms(ro, 1.6 + 0.1 * k, -20 + (k % 2 == 0 ? 4 : -4), 75 + (k % 2 == 0 ? 6 : -6), 0);
        }
        arms(ro, 3.0, -20, 75, 0);
        arms(ro, 3.5, 0, 0, 0);
        priest(ro, 1.2, -60, 40);
        priest(ro, 1.5, -30, 70);
        priest(ro, 3.0, -30, 65);
        ro.snd(1.5, "kesshura.roar", 1.0, 1.0).tl(1.5, "roar;").tl(1.0, "arms;").tl(2.2, "roar;");
        L.add(ro);

        // ---------- Blood Meteor ----------
        Anim me = new Anim("meteor", 7.0, "false");
        arms(me, 0, 0, 0, 0);
        arms(me, 1.2, -170, 25, -10);
        for (double t = 2.0; t <= 5.5; t += 0.5) {
            arms(me, t, -165 + 8 * Math.sin(t * 2), 25 + 6 * Math.cos(t * 3), -10);
        }
        arms(me, 7.0, 0, 0, 0);
        me.r("body", 0, 0, 0, 0).r("body", 1.2, -6, 0, 0).r("body", 5.5, -4, 0, 0).r("body", 7.0, 0, 0, 0);
        me.r("head", 1.2, -25, 0, 0).r("head", 5.5, -20, 0, 0).r("head", 7.0, 0, 0, 0);
        priest(me, 1.2, -150, 30);
        priest(me, 5.5, -150, 30);
        for (double t = 1.5; t <= 5.5; t += 1.0) me.tl(t, "arms;");
        me.snd(1.3, "kesshura.telegraph", 1.0, 0.8);
        L.add(me);

        // ---------- Severed Hands ----------
        Anim sv = new Anim("severed", 3.5, "false");
        arms(sv, 0, 0, 0, 0);
        arms(sv, 1.0, -100, 30, -20);
        arms(sv, 2.0, -130, 70, -5);
        arms(sv, 2.2, -60, -20, -40);
        arms(sv, 3.5, 0, 0, 0);
        sv.r("body", 2.0, -8, 0, 0).r("body", 2.2, 10, 0, 0).r("body", 3.5, 0, 0, 0);
        sv.snd(2.0, "kesshura.grasp", 0.8, 1.2).tl(2.0, "arms;").tl(2.2, "slam;");
        L.add(sv);

        // ---------- Crimson Rush ----------
        Anim ru = new Anim("rush", 2.5, "false");
        arms(ru, 0, 0, 0, 0);
        arms(ru, 1.0, 60, 20, 30);
        arms(ru, 1.2, 80, 10, 20);
        arms(ru, 1.7, 80, 10, 20);
        arms(ru, 2.5, 0, 0, 0);
        ru.r("body", 1.0, 25, 0, 0).r("body", 1.2, 38, 0, 0).r("body", 1.7, 38, 0, 0).r("body", 2.5, 0, 0, 0);
        ru.r("head", 1.0, -15, 0, 0).r("head", 1.7, -22, 0, 0).r("head", 2.5, 0, 0, 0);
        ru.r("skirt", 1.2, -25, 0, 0).r("skirt", 1.7, -25, 0, 0).r("skirt", 2.5, 0, 0, 0);
        priest(ru, 1.0, 40, 10);
        priest(ru, 1.7, 55, 10);
        ru.snd(1.2, "kesshura.whoosh", 1.0, 1.0).tl(1.2, "dust;");
        L.add(ru);

        // ---------- Blood Sea ----------
        Anim se = new Anim("sea", 3.0, "false");
        arms(se, 0, 0, 0, 0);
        arms(se, 0.8, -130, 30, -10);
        arms(se, 1.5, -10, 5, -5);
        arms(se, 2.6, -20, 5, -5);
        arms(se, 3.0, 0, 0, 0);
        se.r("body", 0.8, -8, 0, 0).r("body", 1.5, 14, 0, 0).r("body", 2.6, 10, 0, 0).r("body", 3.0, 0, 0, 0);
        se.p("root", 1.5, 0, -6, 0).p("root", 2.6, 0, -4, 0).p("root", 3.0, 0, 0, 0);
        se.snd(1.5, "kesshura.slam", 1.0, 0.7).tl(1.5, "slam;");
        L.add(se);

        // ---------- Blood Tsunami ----------
        Anim ts = new Anim("tsunami", 3.5, "false");
        arms(ts, 0, 0, 0, 0);
        arms(ts, 1.0, -150, 60, -15);
        arms(ts, 2.0, -150, 60, -15);
        arms(ts, 2.2, -30, -10, -10);
        arms(ts, 3.5, 0, 0, 0);
        ts.r("body", 1.0, -10, 0, 0).r("body", 2.0, -12, 0, 0).r("body", 2.2, 14, 0, 0).r("body", 3.5, 0, 0, 0);
        priest(ts, 1.0, -120, 50);
        priest(ts, 2.0, -120, 50);
        priest(ts, 2.2, -20, 5);
        ts.snd(2.0, "kesshura.tsunami", 0.8, 1.0).tl(2.0, "arms;").tl(2.2, "dust;");
        L.add(ts);

        // ---------- Blood Moon Slash ----------
        Anim sl = new Anim("slash", 2.25, "false");
        arms(sl, 0, 0, 0, 0);
        arms(sl, 0.9, -100, 40, -15);
        arms(sl, 1.0, -110, 45, -15);
        arms(sl, 1.15, -20, -30, -10);
        arms(sl, 2.25, 0, 0, 0);
        sl.r("body", 0, 0, 0, 0).r("body", 0.9, 0, -35, 0).r("body", 1.15, 0, 40, 0).r("body", 2.25, 0, 0, 0);
        sl.r("arm_r", 0.9, -150, 0, -20).r("arm_r", 1.15, -30, 0, -10).r("arm_l", 0.9, -60, 0, 20).r("arm_l", 1.15, -20, 0, 10);
        sl.snd(1.0, "kesshura.slash", 1.0, 1.0).tl(1.1, "dust;").tl(0.5, "arms;");
        L.add(sl);

        // ---------- Thousand Fists ----------
        Anim fi = new Anim("fists", 5.25, "false");
        arms(fi, 0, 0, 0, 0);
        arms(fi, 1.0, 25, 15, 10);
        arms(fi, 1.25, 15, 10, 5);
        for (int i = 0; i < 4; i++) {
            for (int k = 0; k < 10; k++) {
                double t0 = 1.25 + 0.3 * k + 0.075 * i;
                fi.r(BA[i], t0, -20, 0, 6 * out(i)).r(BA[i], t0 + 0.1, -100, 0, 0).r(BA[i], t0 + 0.2, -40, 0, 3 * out(i));
                fi.r(BAF[i], t0 + 0.1, -10, 0, 0).r(BAF[i], t0 + 0.2, -30, 0, 0);
            }
        }
        arms(fi, 4.7, -20, 0, -10);
        arms(fi, 5.25, 0, 0, 0);
        fi.r("body", 1.25, -4, 0, 0).r("body", 4.4, -4, 0, 0).r("body", 5.25, 0, 0, 0);
        for (int k = 0; k < 5; k++) fi.snd(1.25 + 0.6 * k, "kesshura.whoosh", 0.7, 1.4);
        fi.tl(1.25, "arms;").tl(2.5, "arms;").tl(3.75, "arms;");
        L.add(fi);

        // ---------- Crimson Domain (ท่าไม้ตาย) ----------
        Anim dm = new Anim("domain", 24.0, "false");
        arms(dm, 0, 0, 0, 0);
        arms(dm, 1.5, -165, 35, -20);
        for (double t = 2.5; t <= 23.5; t += 1.0) arms(dm, t, -165 + 6 * Math.sin(t * 1.3), 35, -20);
        arms(dm, 24.0, -165, 35, -20);
        dm.r("body", 0, 0, 0, 0).r("body", 1.5, -6, 0, 0).r("body", 24.0, -6, 0, 0);
        dm.r("head", 1.5, -22, 0, 0).r("head", 24.0, -22, 0, 0);
        priest(dm, 1.5, -140, 40);
        priest(dm, 24.0, -140, 40);
        dm.p("root", 1.5, 0, 6, 0).p("root", 24.0, 0, 6, 0);
        for (double t = 1.0; t <= 22.0; t += 3.0) dm.tl(t, "arms;");
        dm.tl(1.4, "roar;");
        L.add(dm);

        // ---------- recover: กลับสู่ท่าปกติหลัง Domain ----------
        Anim rc = new Anim("recover", 1.0, "false");
        arms(rc, 0, -165, 35, -20);
        arms(rc, 1.0, 0, 0, 0);
        rc.r("body", 0, -6, 0, 0).r("head", 0, -22, 0, 0);
        priest(rc, 0, -140, 40);
        rc.p("root", 0, 0, 6, 0).p("root", 1.0, 0, 0, 0);
        L.add(rc);

        // ---------- Blood Rebirth ----------
        Anim rb = new Anim("rebirth", 5.0, "false");
        rb.r("body", 0, 0, 0, 0).r("body", 0.8, 12, 0, 0).r("body", 1.2, -14, 0, 0).r("body", 4.2, -8, 0, 0).r("body", 5.0, 0, 0, 0);
        rb.p("root", 0, 0, 0, 0).p("root", 0.8, 0, -8, 0).p("root", 1.2, 0, 10, 0).p("root", 4.2, 0, 10, 0).p("root", 5.0, 0, 0, 0);
        rb.r("head", 0.8, 25, 0, 0).r("head", 1.2, -30, 0, 0).r("head", 4.2, -15, 0, 0).r("head", 5.0, 0, 0, 0);
        arms(rb, 0, 0, 0, 0);
        arms(rb, 0.8, -40, -30, -80);
        arms(rb, 1.2, -120, 50, -10);
        for (double t = 1.6; t <= 4.0; t += 0.4) arms(rb, t, -110 + 6 * Math.sin(t * 4), 48, -10);
        arms(rb, 4.2, -100, 45, -10);
        arms(rb, 5.0, 0, 0, 0);
        priest(rb, 0.8, -60, -30);
        priest(rb, 1.2, -100, 60);
        priest(rb, 4.2, -80, 50);
        rb.tl(1.2, "slam;").tl(1.2, "roar;").tl(2.0, "arms;").tl(3.0, "arms;").tl(4.0, "arms;");
        L.add(rb);

        // ---------- stagger: Domain ถูกทำลาย ----------
        Anim st = new Anim("stagger", 5.0, "false");
        st.r("body", 0, 0, 0, 0).r("body", 0.3, 25, 0, 0).r("body", 4.4, 20, 0, 0).r("body", 5.0, 0, 0, 0);
        st.r("head", 0.3, 35, 0, 0).r("head", 4.4, 30, 0, 0).r("head", 5.0, 0, 0, 0);
        arms(st, 0, 0, 0, 0);
        arms(st, 0.3, 35, 5, 15);
        arms(st, 4.4, 30, 5, 10);
        arms(st, 5.0, 0, 0, 0);
        priest(st, 0.3, 20, 5);
        priest(st, 4.4, 20, 5);
        st.snd(0.3, "kesshura.veil_break", 1.0, 0.7).tl(0.3, "slam;");
        L.add(st);

        // ---------- death ----------
        Anim de = new Anim("death", 4.5, "hold_on_last_frame");
        de.r("body", 0, 0, 0, 0).r("body", 1.0, 15, 0, 0).r("body", 2.5, 35, 0, 0).r("body", 4.0, 70, 0, 0);
        de.r("head", 1.0, 20, 0, 0).r("head", 2.0, 40, 0, 0).r("head", 4.0, 55, 0, 0);
        de.p("root", 0, 0, 0, 0).p("root", 2.5, 0, 0, 0).p("root", 4.0, 0, -60, 0);
        arms(de, 0, 0, 0, 0);
        arms(de, 1.0, 20, 0, 10);
        arms(de, 4.0, 40, 10, 15);
        priest(de, 1.0, 20, 5);
        priest(de, 4.0, 40, 5);
        de.r("skirt", 4.0, -10, 0, 0);
        de.snd(3.4, "kesshura.slam", 1.0, 0.6).tl(3.4, "slam;").tl(0.2, "roar;");
        L.add(de);
        return L;
    }

    // ================================================================
    //  texture เอฟเฟกต์ (vfx)
    // ================================================================
    static double soft(double d, double half) { return clamp01(half - d + 0.5); }

    static void vfxTextures() throws IOException {
        // ---- วงเวท (rune circle) 256x256 ----
        final int RED = argb(255, 50, 75, 255), GOLD = argb(255, 205, 95, 255);
        save(gen(256, 256, (x, y, w, h) -> {
            double dx = x + 0.5 - 128, dy = y + 0.5 - 128;
            double r = Math.hypot(dx, dy), th = Math.atan2(dy, dx);
            double aRed = 0, aGold = 0;
            aRed = Math.max(aRed, soft(Math.abs(r - 120), 2.2));
            aRed = Math.max(aRed, soft(Math.abs(r - 106), 1.1) * 0.8);
            aGold = Math.max(aGold, soft(Math.abs(r - 70), 1.6));
            double tf = ((th / (Math.PI * 2) * 24) % 1 + 1) % 1;
            double ang = Math.min(tf, 1 - tf) / 24.0 * Math.PI * 2 * r;
            if (r > 108 && r < 117) aRed = Math.max(aRed, soft(ang, 1.2));
            for (int k = 0; k < 8; k++) {
                double a1 = k * Math.PI / 4, a2 = (k + 3) * Math.PI / 4;
                double d = distSeg(dx, dy, Math.cos(a1) * 70, Math.sin(a1) * 70, Math.cos(a2) * 70, Math.sin(a2) * 70);
                aRed = Math.max(aRed, soft(d, 1.4));
            }
            // อักขระ: บล็อกสุ่มระหว่างวงนอก
            if (r > 84 && r < 100) {
                int sector = (int) Math.floor(((th + Math.PI) / (Math.PI * 2)) * 24);
                double sf = ((th + Math.PI) / (Math.PI * 2) * 24) - sector;
                if (hash(sector, 1, 77) > 0.4 && Math.abs(sf - 0.5) < 0.22 && (hash(sector, (int) (r / 4), 3) > 0.35)) aGold = Math.max(aGold, 0.9);
            }
            aGold = Math.max(aGold, soft(Math.abs(r - 12), 1.5));
            if (r < 4) aGold = 1;
            double a = Math.max(aRed, aGold);
            int c = aGold > aRed ? GOLD : RED;
            return (c & 0x00FFFFFF) | ((int) (a * 255) << 24);
        }), "textures/vfx/rune_circle.png");

        // ---- วงแหวนคลื่นกระแทก 128 ----
        save(gen(128, 128, (x, y, w, h) -> {
            double r = Math.hypot(x + 0.5 - 64, y + 0.5 - 64) / 64.0;
            double a = Math.exp(-Math.pow((r - 0.86) / 0.06, 2)) + 0.35 * Math.exp(-Math.pow((r - 0.7) / 0.14, 2));
            a = Math.min(1, a) * (1 - sstep(0.96, 1.0, r));
            int c = lerpC(argb(255, 40, 60, 255), argb(255, 230, 210, 255), Math.exp(-Math.pow((r - 0.86) / 0.025, 2)));
            return (c & 0x00FFFFFF) | ((int) (a * 255) << 24);
        }), "textures/vfx/ring.png");

        // ---- แถบ telegraph 16x64 ----
        save(gen(16, 64, (x, y, w, h) -> {
            boolean stripe = ((x + y) / 6) % 2 == 0;
            double a = stripe ? 0.85 : 0.35;
            if (x < 1 || x > 14) a = 1;
            return argb(255, stripe ? 40 : 20, stripe ? 55 : 30, (int) (a * 255));
        }), "textures/vfx/line.png");

        // ---- รอยฟันพระจันทร์เลือด 256x128 (เสี้ยวเปิดลง) ----
        save(gen(256, 128, (x, y, w, h) -> {
            double px = x + 0.5, py = y + 0.5;
            double dOut = Math.hypot(px - 128, py - 150);
            double dIn = Math.hypot(px - 128, py - 205);
            double m = 140 - dOut, n = dIn - 150;
            if (m <= 0 || n <= 0 || py > 128) return 0;
            double e = Math.min(m, n);
            double core = clamp01(e / 14.0);
            int c = lerpC(argb(255, 30, 50, 255), argb(255, 225, 225, 255), Math.pow(core, 1.4));
            double a = clamp01(e / 3.0) * (0.75 + 0.25 * core);
            return (c & 0x00FFFFFF) | ((int) (a * 255) << 24);
        }), "textures/vfx/slash.png");

        // ---- หนามเลือด 64x128 ----
        save(gen(64, 128, (x, y, w, h) -> {
            double t = (y + 0.5) / 128.0;
            double half = t * 30 + 0.5;
            double d = Math.abs(x + 0.5 - 32);
            if (d > half) return 0;
            double edge = clamp01((half - d) / 2.5);
            double ridge = 1 - clamp01(d / Math.max(1, half));
            int c = lerpC(argb(120, 10, 22, 255), argb(255, 110, 110, 255), (1 - t) * 0.7 + ridge * 0.3);
            c = lerpC(c, argb(255, 220, 220, 255), Math.pow(ridge, 4) * (1 - t));
            return (c & 0x00FFFFFF) | ((int) (edge * 255) << 24);
        }), "textures/vfx/spike.png");

        // ---- อุกกาบาต / หมัดเลือด 128 (เรืองแสง) ----
        save(gen(128, 128, (x, y, w, h) -> {
            double r = Math.hypot(x + 0.5 - 64, y + 0.5 - 64) / 64.0;
            double n = fbm(x * 0.09, y * 0.09, 21);
            double rr = r + (n - 0.5) * 0.25;
            if (rr >= 1) return 0;
            double a = Math.pow(1 - rr, 1.5);
            int c;
            if (rr < 0.22) c = argb(255, 250, 220, 255);
            else if (rr < 0.45) c = lerpC(argb(255, 255, 220, 255), argb(255, 130, 40, 255), (rr - 0.22) / 0.23);
            else c = lerpC(argb(255, 130, 40, 255), argb(210, 20, 30, 255), (rr - 0.45) / 0.55);
            return (c & 0x00FFFFFF) | ((int) (clamp01(a * 1.3) * 255) << 24);
        }), "textures/vfx/meteor.png");

        // ---- คลื่นเลือด 128x64 ----
        save(gen(128, 64, (x, y, w, h) -> {
            double crest = 0.55 + 0.25 * Math.sin(x * 0.16) + 0.15 * Math.sin(x * 0.41 + 1.0) + 0.1 * Math.sin(x * 0.9 + 2.0);
            double topY = (1 - crest) * 64;
            if (y < topY) return 0;
            double depth = (y - topY) / Math.max(1, 64 - topY);
            double foam = 1 - clamp01((y - topY) / 4.0);
            double n = fbm(x * 0.08, y * 0.12, 31);
            int c = lerpC(argb(255, 60, 70, 255), argb(130, 6, 16, 255), depth);
            c = lerpC(c, argb(255, 40, 60, 255), n * 0.35);
            c = lerpC(c, argb(255, 190, 200, 255), foam);
            double a = (0.55 + 0.35 * depth) * (0.75 + n * 0.5);
            return (c & 0x00FFFFFF) | ((int) (clamp01(a) * 255) << 24);
        }), "textures/vfx/wave.png");

        // ---- รอยเลือดบนพื้น 64 ----
        save(gen(64, 64, (x, y, w, h) -> {
            double dx = x + 0.5 - 32, dy = y + 0.5 - 32;
            double r = Math.hypot(dx, dy) / 32.0, th = Math.atan2(dy, dx);
            double lim = 0.55 + 0.3 * vnoise(Math.cos(th) * 2 + 5, Math.sin(th) * 2 + 5, 41) + 0.1 * Math.sin(th * 7);
            boolean drop = hash(x / 4, y / 4, 43) > 0.93 && r < 0.95 && r > 0.6;
            if (r > lim && !drop) return 0;
            double rim = clamp01((r - lim + 0.12) / 0.12);
            int c = lerpC(argb(100, 6, 16, 255), argb(175, 20, 34, 255), rim);
            double a = drop ? 0.9 : 0.92 * (1 - sstep(lim - 0.06, lim, r));
            return (c & 0x00FFFFFF) | ((int) (clamp01(a) * 255) << 24);
        }), "textures/vfx/splat.png");

        // ---- ทะเลเลือด 128 (วงกลมหมุนวน) ----
        save(gen(128, 128, (x, y, w, h) -> {
            double dx = x + 0.5 - 64, dy = y + 0.5 - 64;
            double r = Math.hypot(dx, dy) / 64.0, th = Math.atan2(dy, dx);
            if (r >= 1) return 0;
            double swirl = th + r * 5.0;
            double n = fbm(Math.cos(swirl) * r * 4 + 8, Math.sin(swirl) * r * 4 + 8, 51);
            int c = lerpC(argb(70, 4, 10, 255), argb(190, 22, 38, 255), n);
            double ring = Math.exp(-Math.pow((r - 0.93) / 0.03, 2));
            c = lerpC(c, argb(255, 60, 80, 255), ring * 0.7);
            double a = (0.82 + 0.15 * n) * (1 - sstep(0.88, 1.0, r));
            return (c & 0x00FFFFFF) | ((int) (clamp01(a) * 255) << 24);
        }), "textures/vfx/blood_sea.png");
    }

    // ================================================================
    //  particle / ไอเท็ม
    // ================================================================
    static void particleTextures() throws IOException {
        // ประกายแดง
        save(gen(16, 16, (x, y, w, h) -> {
            double r = Math.hypot(x + 0.5 - 8, y + 0.5 - 8) / 8.0;
            double cross = Math.max(Math.exp(-Math.pow((x + 0.5 - 8) / 1.2, 2)), Math.exp(-Math.pow((y + 0.5 - 8) / 1.2, 2))) * (1 - r);
            double a = clamp01(Math.pow(Math.max(0, 1 - r), 2) * 1.3 + cross * 0.8);
            int c = lerpC(argb(255, 60, 60, 255), argb(255, 235, 220, 255), Math.pow(Math.max(0, 1 - r), 3));
            return (c & 0x00FFFFFF) | ((int) (a * 255) << 24);
        }), "textures/particle/blood_spark.png");
        // ลูกบาศก์เลือด (ไอโซเมตริก)
        save(gen(16, 16, (x, y, w, h) -> {
            double px = x + 0.5 - 8, py = y + 0.5 - 8;
            double ax = Math.abs(px), ay = Math.abs(py);
            if (ax + ay * 1.7 > 8 || ay > 7) return 0;
            int c;
            if (py < -ax * 0.58 - 1.5 + 0.0 && py < 0 - ax * 0.58) c = argb(255, 90, 100, 255); // ด้านบน
            else if (px < 0) c = argb(215, 22, 38, 255);
            else c = argb(150, 10, 26, 255);
            if (ax + ay * 1.7 > 7) c = argb(255, 140, 150, 255);
            return c;
        }), "textures/particle/blood_cube.png");
        // ควันเลือด
        save(gen(16, 16, (x, y, w, h) -> {
            double r = Math.hypot(x + 0.5 - 8, y + 0.5 - 8) / 8.0;
            double n = fbm(x * 0.35, y * 0.35, 61);
            double a = clamp01((1 - r) * (0.6 + n * 0.9));
            return argb(150, 20, 32, (int) (a * 255));
        }), "textures/particle/blood_smoke.png");
    }

    static void itemTexture() throws IOException {
        save(gen(16, 16, (x, y, w, h) -> {
            double dx = x + 0.5 - 8, dy = y + 0.5 - 9;
            double r = Math.hypot(dx, dy);
            // ห่วงเชือกทอง
            if (y >= 1 && y <= 4 && Math.abs(Math.hypot(x + 0.5 - 8, y + 0.5 - 3.5) - 2.3) < 0.8) return argb(235, 190, 70, 255);
            if (r > 5.6) return 0;
            double light = clamp01(0.5 - (dx * 0.5 + dy * 0.6) / 10.0);
            int c = lerpC(argb(110, 8, 20, 255), argb(235, 50, 62, 255), light);
            if (Math.hypot(dx + 2, dy + 2.5) < 1.3) c = argb(255, 210, 210, 255);
            if (r > 4.8) c = lerpC(c, argb(60, 4, 10, 255), 0.5);
            return c;
        }), "textures/item/blood_bead.png");
    }

    // ================================================================
    //  โครงสร้างว่างสำหรับ GameTest (NBT แบบ gzip) ขนาด 24x28x24
    // ================================================================
    static void structure() throws IOException {
        Path p = out.resolve("data/kesshura/structures/empty.nbt");
        Files.createDirectories(p.getParent());
        try (DataOutputStream d = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(p)))) {
            d.writeByte(10);
            d.writeUTF("");
            d.writeByte(9);
            d.writeUTF("size");
            d.writeByte(3);
            d.writeInt(3);
            d.writeInt(24);
            d.writeInt(28);
            d.writeInt(24);
            d.writeByte(9);
            d.writeUTF("entities");
            d.writeByte(10);
            d.writeInt(0);
            d.writeByte(9);
            d.writeUTF("blocks");
            d.writeByte(10);
            d.writeInt(1);
            d.writeByte(9);
            d.writeUTF("pos");
            d.writeByte(3);
            d.writeInt(3);
            d.writeInt(0);
            d.writeInt(0);
            d.writeInt(0);
            d.writeByte(3);
            d.writeUTF("state");
            d.writeInt(0);
            d.writeByte(0);
            d.writeByte(9);
            d.writeUTF("palette");
            d.writeByte(10);
            d.writeInt(1);
            d.writeByte(8);
            d.writeUTF("Name");
            d.writeUTF("minecraft:air");
            d.writeByte(0);
            d.writeByte(3);
            d.writeUTF("DataVersion");
            d.writeInt(3465);
            d.writeByte(0);
        }
    }
}
