package com.morrow.glorymod.geometry;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 内置 3D 宝石模型库（纯几何，客户端渲染、单元测试与配置共用）。
 *
 * <p>本地坐标：底面为平整的封口平面且位于 z=0（贴合部件表面），+z 沿表面法线朝外；
 * 底面轮廓居中且最大外接半径 = 1，最终大小由调用方按 {@code radius} 缩放。
 * 每个四边形保存 4 个顶点（三角形以重复尾顶点补齐 4 顶点）、4 个单位法线与归一化 UV
 * （俯视平面投影铺满模型包围盒，再由类型配置的 UV 窗口映射到宝石贴图）。</p>
 *
 * <p>常见切工（{@link GemStyleCatalog} 可直接按名称配置）：</p>
 * <ul>
 *   <li>{@code round} 圆形（十二边明亮式）、{@code oval} 椭圆形（平滑蛋面）、
 *       {@code emerald} 祖母绿形（切角长方形阶梯刻面）、{@code asscher} 阿斯切形（切角正方形阶梯刻面）、
 *       {@code princess} 公主方形（直角方形明亮式）、{@code cushion} 垫形（圆角方形）、
 *       {@code pear} 梨形/水滴形、{@code marquise} 马眼形、{@code heart} 心形、
 *       {@code radiant} 雷迪恩形（切角长方形明亮式）、{@code trillion} 三角形/盾形（圆角三角）、
 *       {@code baguette} 长方形/梯方形（细长阶梯刻面）；</li>
 *   <li>另有 {@code octagon8} 八边切面（钻石专用：四条直边 + 四条斜边，两条长斜边两条短斜边）、
 *       {@code prism6} 六边棱柱、{@code sphere12} 十二边球冠、{@code hemisphere12} 十二边半球体
 *       供旧配置/旧存档兼容。</li>
 * </ul>
 */
public final class GemModels {

    /** 一个四边形：xyz=4 顶点（12）、nrm=4 个法线（12）、uv=4 组归一化 UV（8，0..1）。 */
    public record Quad(float[] xyz, float[] nrm, float[] uv) {
    }

    private GemModels() {
    }

    private static final ConcurrentHashMap<String, List<Quad>> CACHE = new ConcurrentHashMap<>();

    /** 构建指定模型的几何（结果缓存且不可变）。未知模型回落默认椭圆蛋面。 */
    public static List<Quad> build(String model) {
        String key = com.morrow.glorymod.part.GemStyleCatalog.normalizeModel(model);
        return CACHE.computeIfAbsent(key, GemModels::create);
    }

    private static List<Quad> create(String model) {
        return switch (model) {
            case "round" -> round();
            case "oval" -> oval();
            case "emerald" -> emerald();
            case "asscher" -> asscher();
            case "princess" -> princess();
            case "cushion" -> cushion();
            case "pear" -> pear();
            case "marquise" -> marquise();
            case "heart" -> heart();
            case "radiant" -> radiant();
            case "trillion" -> trillion();
            case "baguette" -> baguette();
            case "octagon8" -> octagon8();
            case "prism6" -> prism6();
            case "sphere12" -> sphere12();
            case "hemisphere12" -> hemisphere12();
            default -> oval();
        };
    }

    // ------------------------------------------------------------------ 平滑圆顶类

    /** 十二边半球体（通用回退/旧配置兼容）。 */
    private static List<Quad> hemisphere12() {
        return dome(12, 1f, 1f, 0.95f, new float[]{0f, 22.5f, 45f, 67.5f}, 0f);
    }

    /** 十二边球冠（青金石）：更圆润的低面球顶。 */
    private static List<Quad> sphere12() {
        return dome(12, 1f, 1f, 1.02f, new float[]{0f, 30f, 60f}, 0f);
    }

    /** 椭圆形（Oval，紫水晶默认）：平滑椭球蛋面，椭圆底 0.74×1.00、高 0.86，无锐角。 */
    private static List<Quad> oval() {
        return dome(12, 0.74f, 1.00f, 0.86f, new float[]{0f, 30f, 60f}, 0f);
    }

    /**
     * 低面数平滑圆顶/椭球：底面为椭圆 (rx, ry)、总高 height，elevationsDeg 为从底到顶的环带仰角；
     * taper 为向上收窄系数（0=椭球，&gt;0 上部更纤细但仍圆润）。底面在 z=0 封平。
     */
    private static List<Quad> dome(int seg, float rx, float ry, float height, float[] elevationsDeg, float taper) {
        List<Quad> out = new ArrayList<>();
        UvMap uv = UvMap.symmetric(rx, ry);
        float[][] rings = new float[elevationsDeg.length][];
        for (int r = 0; r < elevationsDeg.length; r++) {
            double a = Math.toRadians(elevationsDeg[r]);
            float s = (float) Math.sin(a);
            float taperScale = Math.max(0f, 1f - taper * s);
            float rad = (float) Math.cos(a) * taperScale;
            rings[r] = ellipse(seg, rx * rad, ry * rad, height * s);
        }
        for (int r = 0; r + 1 < rings.length; r++) {
            addStripSmooth(out, rings[r], rings[r + 1], rx, ry, height, uv);
        }
        addApexSmooth(out, rings[rings.length - 1], height, rx, ry, height, uv);
        addCapFlat(out, rings[0], 0f, true, uv);
        return List.copyOf(out);
    }

    // ------------------------------------------------------------------ 常见切工

    /** 圆形（Round）：十二边圆形明亮式切工，平底 + 直腰 + 弧面冠部收拢到圆台面。 */
    private static List<Quad> round() {
        return facetedPrism(regularPolygon(12, 0f), 0.34f, new float[]{0.64f}, new float[]{0.84f});
    }

    /** 祖母绿形（Emerald）：长方形切去四角（四条直边 + 四条 45° 斜边），阶梯式刻面冠部与大台面。 */
    private static List<Quad> emerald() {
        float[][] outline = cutCornerRect(0.72f, 1.0f, 0.26f);
        return facetedPrism(outline, 0.28f, new float[]{0.86f, 0.72f}, new float[]{0.48f, 0.72f});
    }

    /** 阿斯切形（Asscher）：近正方形、四角切角，阶梯式同心几何刻面。 */
    private static List<Quad> asscher() {
        float[][] outline = cutCornerRect(1.0f, 1.0f, 0.34f);
        return facetedPrism(outline, 0.28f, new float[]{0.84f, 0.70f}, new float[]{0.48f, 0.72f});
    }

    /** 公主方形（Princess）：方形、保留四个尖角，现代感强的明亮式单冠。 */
    private static List<Quad> princess() {
        return facetedPrism(regularPolygon(4, 45f), 0.34f, new float[]{0.58f}, new float[]{0.86f});
    }

    /** 垫形（Cushion，石英默认）：圆角方形轮廓（四角圆润）明亮式冠部，兼具古典感。 */
    private static List<Quad> cushion() {
        float[][] square = {{1f, -1f}, {1f, 1f}, {-1f, 1f}, {-1f, -1f}};
        float[][] outline = roundPolygon(square, 0.46f, 2);
        return facetedPrism(outline, 0.32f, new float[]{0.60f}, new float[]{0.85f});
    }

    /** 梨形／水滴形（Pear）：下端圆润、上端收尖的对称水滴轮廓，明亮式冠部。 */
    private static List<Quad> pear() {
        float cx = 0f, cy = -0.22f, r = 0.68f, apexY = 1.0f;
        float d = apexY - cy;
        double beta = Math.acos(r / d);
        float aLeft = (float) (Math.PI / 2 + beta);
        float aRight = (float) (Math.PI / 2 - beta);
        List<float[]> pts = new ArrayList<>();
        pts.add(new float[]{cx, apexY});
        int n = 10;
        // 弧从左侧切点沿底部到右侧切点（逆时针：角度递增）
        float start = aLeft;
        float end = aRight + (float) (Math.PI * 2);
        for (int i = 0; i <= n; i++) {
            float a = start + (end - start) * i / n;
            pts.add(new float[]{cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r});
        }
        return facetedPrism(outlineOf(pts), 0.30f, new float[]{0.58f}, new float[]{0.84f});
    }

    /** 马眼形／榄尖形（Marquise）：两端收尖、整体修长的对称橄榄形轮廓，明亮式冠部。 */
    private static List<Quad> marquise() {
        float w = 0.60f;
        float xc = (w * w - 1f) / (2f * w); // 右侧弧所在圆心（x 为负）
        float radius = w - xc;
        float beta = (float) Math.atan2(1f, -xc);
        List<float[]> pts = new ArrayList<>();
        int n = 5;
        // 右弧：下尖角 → 右腰 → 上尖角（逆时针）
        for (int i = 0; i <= n; i++) {
            float a = -beta + 2f * beta * i / n;
            pts.add(new float[]{xc + (float) Math.cos(a) * radius, (float) Math.sin(a) * radius});
        }
        // 左弧：上尖角 → 左腰 → 下尖角（逆时针），跳过两端重复点
        for (int i = 1; i < n; i++) {
            float a = (float) Math.PI - beta + 2f * beta * i / n;
            pts.add(new float[]{-xc + (float) Math.cos(a) * radius, (float) Math.sin(a) * radius});
        }
        return facetedPrism(outlineOf(pts), 0.32f, new float[]{0.58f}, new float[]{0.84f});
    }

    /** 心形（Heart）：左右对称、顶部缺口清晰的心形轮廓，明亮式冠部。 */
    private static List<Quad> heart() {
        int n = 16;
        List<float[]> pts = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double t = Math.PI * 2 * i / n;
            double x = 16 * Math.pow(Math.sin(t), 3);
            double y = 13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t);
            pts.add(new float[]{(float) x, (float) y});
        }
        return facetedPrism(outlineOf(pts), 0.32f, new float[]{0.56f}, new float[]{0.84f});
    }

    /** 雷迪恩形（Radiant）：长方形切角 + 明亮式冠部（介于祖母绿阶梯与明亮式之间）。 */
    private static List<Quad> radiant() {
        float[][] outline = cutCornerRect(0.80f, 1.0f, 0.22f);
        return facetedPrism(outline, 0.34f, new float[]{0.58f}, new float[]{0.86f});
    }

    /** 三角形／盾形（Trillion）：三边等长、三个角圆润的三角形轮廓，明亮式冠部。 */
    private static List<Quad> trillion() {
        float[][] tri = regularPolygon(3, 90f);
        float[][] outline = roundPolygon(tri, 0.22f, 2);
        return facetedPrism(outline, 0.30f, new float[]{0.56f}, new float[]{0.82f});
    }

    /** 长方形／梯方形（Baguette）：细长矩形、线条规整，阶梯式刻面。 */
    private static List<Quad> baguette() {
        float[][] outline = cutCornerRect(0.40f, 1.0f, 0f);
        return facetedPrism(outline, 0.28f, new float[]{0.80f, 0.64f}, new float[]{0.48f, 0.70f});
    }

    /** 八边切面宝石（钻石默认）：四条直边 + 四条斜边（上方两条短斜边、下方两条长斜边），折面棱柱式冠部。 */
    private static final float[][] OCTAGON_FOOTPRINT = {
            {0.8944272f, -0.2683282f},  // 右下：竖边下端
            {0.8944272f, 0.4114365f},   // 右上：竖边上端
            {0.4472136f, 0.8944272f},   // 上右：上横边右端（右上斜边 = 短斜边）
            {-0.4472136f, 0.8944272f},  // 上左：上横边左端
            {-0.8944272f, 0.4114365f},  // 左上：竖边上端
            {-0.8944272f, -0.2683282f}, // 左下：竖边下端
            {-0.3041052f, -0.8944272f}, // 下左：下横边左端（左下斜边 = 长斜边）
            {0.3041052f, -0.8944272f}   // 下右：下横边右端
    };

    private static List<Quad> octagon8() {
        return facetedPrism(OCTAGON_FOOTPRINT, 0.50f, new float[]{0.58f}, new float[]{0.86f});
    }

    /** 六边棱柱（绿宝石默认/旧配置兼容）：平底 + 直腰 + 收顶 + 平顶。 */
    private static List<Quad> prism6() {
        return facetedPrism(regularPolygon(6, 0f), 0.55f, new float[]{0.62f}, new float[]{0.90f});
    }

    // ------------------------------------------------------------------ 几何构建工具

    /** 归一化 UV 映射：模型包围盒 → [0,1]（俯视平面投影，v 轴向下）。 */
    private record UvMap(float minX, float maxX, float minY, float maxY) {
        static UvMap symmetric(float rx, float ry) {
            return new UvMap(-rx, rx, -ry, ry);
        }

        static UvMap of(float[][] outline) {
            float x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y0 = Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
            for (float[] p : outline) {
                x0 = Math.min(x0, p[0]);
                x1 = Math.max(x1, p[0]);
                y0 = Math.min(y0, p[1]);
                y1 = Math.max(y1, p[1]);
            }
            return new UvMap(x0, x1, y0, y1);
        }

        float u(float x) {
            return clamp01((x - minX) / Math.max(1e-6f, maxX - minX));
        }

        float v(float y) {
            return clamp01((maxY - y) / Math.max(1e-6f, maxY - minY));
        }

        private static float clamp01(float v) {
            return Math.max(0f, Math.min(1f, v));
        }
    }

    /**
     * 折面棱柱式切工：沿 CCW 轮廓生成平底 → 直腰（girdleZ）→ 若干向内收拢的冠部阶梯环
     * （crownScales/crownZs 从下到上）→ 平顶台面；每片使用面法线保持切面晶体感。
     */
    private static List<Quad> facetedPrism(float[][] rawOutline, float girdleZ, float[] crownScales, float[] crownZs) {
        float[][] outline = normalizeOutline(rawOutline);
        UvMap uv = UvMap.of(outline);
        List<Quad> out = new ArrayList<>();
        float[] base = ring(outline, 1f, 0f);
        float[] girdle = ring(outline, 1f, girdleZ);
        addStripFlat(out, base, girdle, uv);
        float[] prev = girdle;
        float prevZ = girdleZ;
        for (int i = 0; i < crownScales.length; i++) {
            float[] cur = ring(outline, crownScales[i], crownZs[i]);
            addStripFlat(out, prev, cur, uv);
            prev = cur;
            prevZ = crownZs[i];
        }
        addCapFlat(out, prev, prevZ, false, uv);
        addCapFlat(out, base, 0f, true, uv);
        return List.copyOf(out);
    }

    private static float[] ring(float[][] outline, float scale, float z) {
        float[] r = new float[outline.length * 3];
        for (int i = 0; i < outline.length; i++) {
            r[3 * i] = outline[i][0] * scale;
            r[3 * i + 1] = outline[i][1] * scale;
            r[3 * i + 2] = z;
        }
        return r;
    }

    /** 确保轮廓逆时针、平移到包围盒中心、并把最大外接半径缩放到 1。 */
    private static float[][] normalizeOutline(float[][] raw) {
        int n = raw.length;
        float[][] pts = new float[n][2];
        for (int i = 0; i < n; i++) {
            pts[i][0] = raw[i][0];
            pts[i][1] = raw[i][1];
        }
        double area2 = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            area2 += pts[i][0] * pts[j][1] - pts[j][0] * pts[i][1];
        }
        if (area2 < 0) {
            for (int l = 0, r = n - 1; l < r; l++, r--) {
                float tx = pts[l][0], ty = pts[l][1];
                pts[l][0] = pts[r][0];
                pts[l][1] = pts[r][1];
                pts[r][0] = tx;
                pts[r][1] = ty;
            }
        }
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (float[] p : pts) {
            minX = Math.min(minX, p[0]);
            maxX = Math.max(maxX, p[0]);
            minY = Math.min(minY, p[1]);
            maxY = Math.max(maxY, p[1]);
        }
        float cx = (minX + maxX) * 0.5f, cy = (minY + maxY) * 0.5f;
        float maxR = 0f;
        for (float[] p : pts) {
            p[0] -= cx;
            p[1] -= cy;
            maxR = Math.max(maxR, (float) Math.hypot(p[0], p[1]));
        }
        if (maxR > 1e-6f) {
            float inv = 1f / maxR;
            for (float[] p : pts) {
                p[0] *= inv;
                p[1] *= inv;
            }
        }
        return pts;
    }

    private static float[][] outlineOf(List<float[]> pts) {
        return pts.toArray(new float[0][]);
    }

    /** 正 n 边形（外接半径 1，角度逆时针，起始角 startDeg）。 */
    private static float[][] regularPolygon(int n, float startDeg) {
        float[][] p = new float[n][2];
        double start = Math.toRadians(startDeg);
        for (int i = 0; i < n; i++) {
            double a = start + Math.PI * 2 * i / n;
            p[i][0] = (float) Math.cos(a);
            p[i][1] = (float) Math.sin(a);
        }
        return p;
    }

    /** 切角矩形：半宽 halfW、半高 halfH、四角切边 cut（0 = 尖角矩形），CCW。 */
    private static float[][] cutCornerRect(float halfW, float halfH, float cut) {
        if (cut <= 1e-5f) {
            return new float[][]{{halfW, -halfH}, {halfW, halfH}, {-halfW, halfH}, {-halfW, -halfH}};
        }
        return new float[][]{
                {halfW, -halfH + cut},
                {halfW, halfH - cut},
                {halfW - cut, halfH},
                {-halfW + cut, halfH},
                {-halfW, halfH - cut},
                {-halfW, -halfH + cut},
                {-halfW + cut, -halfH},
                {halfW - cut, -halfH}};
    }

    /** 把凸多边形（CCW）的每个尖角替换为半径 radius 的圆弧（每角 seg 段），得到圆润轮廓。 */
    private static float[][] roundPolygon(float[][] pts, float radius, int seg) {
        int n = pts.length;
        List<float[]> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            float[] prev = pts[(i + n - 1) % n], cur = pts[i], next = pts[(i + 1) % n];
            float ux = prev[0] - cur[0], uy = prev[1] - cur[1];
            float vx = next[0] - cur[0], vy = next[1] - cur[1];
            float ul = (float) Math.hypot(ux, uy), vl = (float) Math.hypot(vx, vy);
            ux /= ul; uy /= ul; vx /= vl; vy /= vl;
            float cos = Math.max(-1f, Math.min(1f, ux * vx + uy * vy));
            float half = (float) (Math.acos(cos) * 0.5);
            float tanHalf = (float) Math.tan(half);
            float sinHalf = (float) Math.sin(half);
            float t = Math.min(radius / tanHalf, Math.min(ul, vl) * 0.45f);
            float r = t * tanHalf;
            float sx = cur[0] + ux * t, sy = cur[1] + uy * t;
            float ex = cur[0] + vx * t, ey = cur[1] + vy * t;
            float bx = ux + vx, by = uy + vy;
            float bl = (float) Math.hypot(bx, by);
            bx /= bl; by /= bl;
            float ox = cur[0] + bx * (r / sinHalf);
            float oy = cur[1] + by * (r / sinHalf);
            float a0 = (float) Math.atan2(sy - oy, sx - ox);
            float a1 = (float) Math.atan2(ey - oy, ex - ox);
            float delta = a1 - a0;
            while (delta < 0) delta += (float) (Math.PI * 2);
            while (delta > Math.PI * 2) delta -= (float) (Math.PI * 2);
            for (int j = 0; j <= seg; j++) {
                float a = a0 + delta * j / seg;
                out.add(new float[]{ox + (float) Math.cos(a) * r, oy + (float) Math.sin(a) * r});
            }
        }
        return out.toArray(new float[0][]);
    }

    /** 椭圆环：n 个顶点（x,y,z），半径 rx/ry，角度从 0 起逆时针。 */
    private static float[] ellipse(int n, float rx, float ry, float z) {
        float[] out = new float[n * 3];
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2.0 * i / n;
            out[3 * i] = (float) Math.cos(a) * rx;
            out[3 * i + 1] = (float) Math.sin(a) * ry;
            out[3 * i + 2] = z;
        }
        return out;
    }

    /** 平滑环带：法线取椭球外法线（x/rx², y/ry², z/h²），相邻面片平滑过渡无折线缝隙。 */
    private static void addStripSmooth(List<Quad> out, float[] lower, float[] upper,
                                       float rx, float ry, float height, UvMap uv) {
        int n = lower.length / 3;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float[] a = {lower[3 * i], lower[3 * i + 1], lower[3 * i + 2]};
            float[] b = {lower[3 * j], lower[3 * j + 1], lower[3 * j + 2]};
            float[] c = {upper[3 * j], upper[3 * j + 1], upper[3 * j + 2]};
            float[] d = {upper[3 * i], upper[3 * i + 1], upper[3 * i + 2]};
            emitQuad(out, new float[][]{a, b, c, d}, new float[][]{
                    ellipsoidNormal(a, rx, ry, height), ellipsoidNormal(b, rx, ry, height),
                    ellipsoidNormal(c, rx, ry, height), ellipsoidNormal(d, rx, ry, height)}, uv);
        }
    }

    private static void addApexSmooth(List<Quad> out, float[] ring, float apexZ,
                                      float rx, float ry, float height, UvMap uv) {
        int n = ring.length / 3;
        float[] apex = {0f, 0f, apexZ};
        float[] apexN = {0f, 0f, 1f};
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float[] a = {ring[3 * i], ring[3 * i + 1], ring[3 * i + 2]};
            float[] b = {ring[3 * j], ring[3 * j + 1], ring[3 * j + 2]};
            emitQuad(out, new float[][]{a, b, apex, apex},
                    new float[][]{ellipsoidNormal(a, rx, ry, height), ellipsoidNormal(b, rx, ry, height), apexN, apexN}, uv);
        }
    }

    /** 平直环带：整片共用同一个面法线（按逆时针环绕直接取朝外法线，保持切面晶体感）。 */
    private static void addStripFlat(List<Quad> out, float[] lower, float[] upper, UvMap uv) {
        int n = lower.length / 3;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float[] a = {lower[3 * i], lower[3 * i + 1], lower[3 * i + 2]};
            float[] b = {lower[3 * j], lower[3 * j + 1], lower[3 * j + 2]};
            float[] c = {upper[3 * j], upper[3 * j + 1], upper[3 * j + 2]};
            float[] d = {upper[3 * i], upper[3 * i + 1], upper[3 * i + 2]};
            addFlatQuad(out, a, b, c, d, uv);
        }
    }

    /** 平面封盖（多边形扇形，down=true 为朝 -z 的平底，false 为朝 +z 的平顶台面）。 */
    private static void addCapFlat(List<Quad> out, float[] ring, float z, boolean down, UvMap uv) {
        int n = ring.length / 3;
        float[] center = {0f, 0f, z};
        float[] nrm = {0f, 0f, down ? -1f : 1f};
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float[] a = {ring[3 * i], ring[3 * i + 1], z};
            float[] b = {ring[3 * j], ring[3 * j + 1], z};
            if (down) {
                emitQuad(out, new float[][]{center, b, a, a}, new float[][]{nrm, nrm, nrm, nrm}, uv);
            } else {
                emitQuad(out, new float[][]{center, a, b, b}, new float[][]{nrm, nrm, nrm, nrm}, uv);
            }
        }
    }

    private static float[] ellipsoidNormal(float[] p, float rx, float ry, float height) {
        float nx = p[0] / (rx * rx);
        float ny = p[1] / (ry * ry);
        float nz = p[2] / (height * height);
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-6f) return new float[]{0f, 0f, 1f};
        return new float[]{nx / len, ny / len, nz / len};
    }

    private static void addFlatQuad(List<Quad> out, float[] a, float[] b, float[] c, float[] d, UvMap uv) {
        float e1x = b[0] - a[0], e1y = b[1] - a[1], e1z = b[2] - a[2];
        float e2x = c[0] - a[0], e2y = c[1] - a[1], e2z = c[2] - a[2];
        if (e2x == 0 && e2y == 0 && e2z == 0) {
            e2x = d[0] - a[0]; e2y = d[1] - a[1]; e2z = d[2] - a[2];
        }
        float nx = e1y * e2z - e1z * e2y;
        float ny = e1z * e2x - e1x * e2z;
        float nz = e1x * e2y - e1y * e2x;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-6f) {
            nx = 0; ny = 0; nz = 1;
        } else {
            nx /= len; ny /= len; nz /= len;
        }
        float[] nrm = {nx, ny, nz};
        emitQuad(out, new float[][]{a, b, c, d}, new float[][]{nrm, nrm, nrm, nrm}, uv);
    }

    /** 写出四边形；UV 为俯视平面投影并按模型包围盒归一化到 0..1。 */
    private static void emitQuad(List<Quad> out, float[][] pts, float[][] nrms, UvMap uv) {
        float[] xyz = new float[12];
        float[] nrm = new float[12];
        float[] uvs = new float[8];
        for (int i = 0; i < 4; i++) {
            float[] p = pts[i];
            xyz[3 * i] = p[0];
            xyz[3 * i + 1] = p[1];
            xyz[3 * i + 2] = p[2];
            float[] n = nrms[i];
            nrm[3 * i] = n[0];
            nrm[3 * i + 1] = n[1];
            nrm[3 * i + 2] = n[2];
            uvs[2 * i] = uv.u(p[0]);
            uvs[2 * i + 1] = uv.v(p[1]);
        }
        out.add(new Quad(xyz, nrm, uvs));
    }
}
