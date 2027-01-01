package com.morrow.glorymod.geometry;

import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;

/**
 * 外部模型导入（docs/60 M6，纯 Java，客户端与服务端共用）：Wavefront OBJ（+ 可选 PNG 贴图）→ {@link PartMeshData}。
 *
 * <ul>
 *   <li>支持 {@code v} / {@code vt} / {@code f}（{@code v}、{@code v/vt}、{@code v//vn}、{@code v/vt/vn}）；N 边形扇形三角化；</li>
 *   <li>{@code g} / {@code o} → 材质组（缺省 {@code body}）；忽略 {@code vn} / {@code mtllib} 等；</li>
 *   <li>按「位置 + uv」焊接重复顶点，去除退化面；</li>
 *   <li>归一：最长 AABB 边缩放到目标长度，包围盒中心移到原点；</li>
 *   <li>绕序：按有向体积（退化时按质心外法线）判定，整体翻转使面朝外；</li>
 *   <li>有 {@code vt} → 逐角 UV + 可选内嵌贴图（默认外观：自带贴图 + 材料色调乘色）；无 {@code vt} → 沿用材料图集模式。</li>
 * </ul>
 */
public final class ObjImporter {

    public static final int MAX_OBJ_CHARS = 300_000;
    public static final float DEFAULT_TARGET_LENGTH = 0.6f;
    public static final int MAX_TEXTURE_DIM = 256;
    private static final float MIN_LENGTH = 0.05f;
    private static final float MAX_LENGTH = 2.0f;

    private ObjImporter() {
    }

    public record Result(boolean ok, PartMeshData mesh, String error) {
        static Result fail(String error) {
            return new Result(false, null, error);
        }

        static Result ok(PartMeshData mesh) {
            return new Result(true, mesh, "");
        }
    }

    // ------------------------------------------------------------------ 入口

    public static Result importMesh(String objText, byte[] png, float targetLength) {
        return importMesh(objText, png, targetLength, true);
    }

    /**
     * @param textureTintFromMaterial 有内嵌贴图时：true = 自带贴图 + 材料色调乘色（默认）；false = 仅自带贴图（换材不变色）
     */
    public static Result importMesh(String objText, byte[] png, float targetLength, boolean textureTintFromMaterial) {
        if (objText == null || objText.isBlank()) {
            return Result.fail("empty_obj");
        }
        if (objText.length() > MAX_OBJ_CHARS) {
            return Result.fail("obj_too_large");
        }
        float target = Float.isFinite(targetLength) ? targetLength : DEFAULT_TARGET_LENGTH;
        target = Math.max(MIN_LENGTH, Math.min(MAX_LENGTH, target));

        boolean hasTexture = png != null && png.length > 0;
        if (hasTexture) {
            if (!MeshJson.isPng(png)) {
                return Result.fail("texture_not_png");
            }
            if (png.length > PartMeshData.MAX_TEXTURE_BYTES) {
                return Result.fail("texture_too_large");
            }
            int[] wh = pngDimensions(png);
            if (wh == null || wh[0] <= 0 || wh[1] <= 0) {
                return Result.fail("texture_invalid");
            }
            if (wh[0] > MAX_TEXTURE_DIM || wh[1] > MAX_TEXTURE_DIM) {
                return Result.fail("texture_dimensions");
            }
        }

        List<float[]> rawV = new ArrayList<>();
        List<float[]> rawVt = new ArrayList<>();
        List<RawFace> rawFaces = new ArrayList<>();
        String group = "body";

        String[] lines = objText.split("\\r?\\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            int hash = line.indexOf('#');
            if (hash >= 0) {
                line = line.substring(0, hash).trim();
            }
            String[] parts = line.split("\\s+");
            if (parts.length == 0) {
                continue;
            }
            switch (parts[0]) {
                case "v" -> {
                    if (parts.length < 4) {
                        return Result.fail("bad_vertex");
                    }
                    float[] v = new float[3];
                    for (int i = 0; i < 3; i++) {
                        try {
                            v[i] = Float.parseFloat(parts[i + 1]);
                        } catch (NumberFormatException e) {
                            return Result.fail("bad_vertex");
                        }
                        if (!Float.isFinite(v[i])) {
                            return Result.fail("bad_vertex");
                        }
                    }
                    rawV.add(v);
                }
                case "vt" -> {
                    if (parts.length < 3) {
                        return Result.fail("bad_uv");
                    }
                    try {
                        float u = Float.parseFloat(parts[1]);
                        float v = Float.parseFloat(parts[2]);
                        if (!Float.isFinite(u) || !Float.isFinite(v)) {
                            return Result.fail("bad_uv");
                        }
                        // OBJ 的 v 轴向上，Minecraft 贴图 v 轴向下
                        rawVt.add(new float[]{u, 1f - v});
                    } catch (NumberFormatException e) {
                        return Result.fail("bad_uv");
                    }
                }
                case "g", "o" -> {
                    String name = parts.length > 1 ? sanitizeGroup(parts[1]) : "body";
                    group = name.isEmpty() ? "body" : name;
                }
                case "f" -> {
                    if (parts.length < 4) {
                        return Result.fail("face_too_few_vertices");
                    }
                    int n = parts.length - 1;
                    int[] vi = new int[n];
                    int[] ti = new int[n];
                    boolean allVt = true;
                    for (int i = 0; i < n; i++) {
                        String[] sub = parts[i + 1].split("/", -1);
                        int vIdx;
                        try {
                            vIdx = parseIndex(sub[0], rawV.size());
                        } catch (RuntimeException e) {
                            return Result.fail("bad_face_index");
                        }
                        if (vIdx < 0) {
                            return Result.fail("bad_face_index");
                        }
                        vi[i] = vIdx;
                        if (sub.length >= 2 && !sub[1].isEmpty()) {
                            int tIdx;
                            try {
                                tIdx = parseIndex(sub[1], rawVt.size());
                            } catch (RuntimeException e) {
                                return Result.fail("bad_uv_index");
                            }
                            if (tIdx < 0) {
                                return Result.fail("bad_uv_index");
                            }
                            ti[i] = tIdx;
                        } else {
                            ti[i] = -1;
                            allVt = false;
                        }
                    }
                    rawFaces.add(new RawFace(vi, allVt ? ti : null, group));
                }
                default -> {
                    // 忽略 vn / mtllib / usemtl / s 等
                }
            }
        }
        if (rawV.isEmpty() || rawFaces.isEmpty()) {
            return Result.fail("empty_obj");
        }

        // 焊接（位置 + uv 相同合并），多边形按顶点数去重退化角
        Map<String, Integer> weld = new LinkedHashMap<>();
        List<float[]> verts = new ArrayList<>();
        List<PartMeshData.MeshFace> faces = new ArrayList<>();
        for (RawFace rf : rawFaces) {
            int[] idx = new int[rf.vi.length];
            float[][] cu = rf.ti == null ? null : new float[rf.vi.length][];
            for (int c = 0; c < rf.vi.length; c++) {
                float[] p = rawV.get(rf.vi[c]);
                float u = rf.ti == null ? 0f : rawVt.get(rf.ti[c])[0];
                float v = rf.ti == null ? 0f : rawVt.get(rf.ti[c])[1];
                String key = r4(p[0]) + "," + r4(p[1]) + "," + r4(p[2]) + "|" + (rf.ti == null ? "n" : r4(u) + "," + r4(v));
                Integer existing = weld.get(key);
                if (existing == null) {
                    if (verts.size() >= PartMeshData.MAX_VERTICES) {
                        return Result.fail("too_many_vertices");
                    }
                    existing = verts.size();
                    weld.put(key, existing);
                    verts.add(new float[]{p[0], p[1], p[2]});
                }
                idx[c] = existing;
                if (cu != null) {
                    cu[c] = new float[]{rawVt.get(rf.ti[c])[0], rawVt.get(rf.ti[c])[1]};
                }
            }
            // 去掉连续重复角（含首尾闭合重复）
            List<Integer> ids = new ArrayList<>();
            List<float[]> uvs = cu == null ? null : new ArrayList<>();
            for (int c = 0; c < idx.length; c++) {
                if (!ids.isEmpty() && ids.get(ids.size() - 1) == idx[c]) {
                    continue;
                }
                ids.add(idx[c]);
                if (uvs != null) {
                    uvs.add(cu[c]);
                }
            }
            if (ids.size() > 1 && ids.get(0).equals(ids.get(ids.size() - 1))) {
                ids.remove(ids.size() - 1);
                if (uvs != null) {
                    uvs.remove(uvs.size() - 1);
                }
            }
            if (ids.size() < 3) {
                continue;
            }
            if (ids.size() == 4) {
                if (faces.size() >= PartMeshData.MAX_FACES) {
                    return Result.fail("too_many_faces");
                }
                faces.add(new PartMeshData.MeshFace(ids, rf.group, 0, uvs));
            } else {
                // N 边形扇形三角化
                for (int i = 1; i < ids.size() - 1; i++) {
                    List<Integer> tri = List.of(ids.get(0), ids.get(i), ids.get(i + 1));
                    if (tri.get(0).equals(tri.get(1)) || tri.get(1).equals(tri.get(2)) || tri.get(0).equals(tri.get(2))) {
                        continue;
                    }
                    if (faces.size() >= PartMeshData.MAX_FACES) {
                        return Result.fail("too_many_faces");
                    }
                    List<float[]> tuv = uvs == null ? null : List.of(uvs.get(0), uvs.get(i), uvs.get(i + 1));
                    faces.add(new PartMeshData.MeshFace(tri, rf.group, 0, tuv));
                }
            }
        }
        if (faces.isEmpty()) {
            return Result.fail("degenerate_mesh");
        }

        // 归一：最长边 = target，包围盒中心移到原点
        float[] b = bounds(verts);
        float cx = (b[0] + b[3]) * 0.5f, cy = (b[1] + b[4]) * 0.5f, cz = (b[2] + b[5]) * 0.5f;
        float ex = b[3] - b[0], ey = b[4] - b[1], ez = b[5] - b[2];
        float maxEdge = Math.max(ex, Math.max(ey, ez));
        if (!(maxEdge > 1e-6f)) {
            return Result.fail("degenerate_mesh");
        }
        float scale = target / maxEdge;
        List<float[]> norm = new ArrayList<>(verts.size());
        for (float[] v : verts) {
            float nx = PartMeshData.round4((v[0] - cx) * scale);
            float ny = PartMeshData.round4((v[1] - cy) * scale);
            float nz = PartMeshData.round4((v[2] - cz) * scale);
            if (Math.abs(nx) > PartMeshData.MAX_COORD || Math.abs(ny) > PartMeshData.MAX_COORD
                    || Math.abs(nz) > PartMeshData.MAX_COORD) {
                return Result.fail("mesh_too_large");
            }
            norm.add(new float[]{nx, ny, nz});
        }

        // 去退化面（焊接后可能产生零面积面）
        List<PartMeshData.MeshFace> nonDeg = new ArrayList<>();
        for (PartMeshData.MeshFace f : faces) {
            if (polygonArea(norm, f) > 1e-10) {
                nonDeg.add(f);
            }
        }
        if (nonDeg.isEmpty()) {
            return Result.fail("degenerate_mesh");
        }
        faces = nonDeg;

        // 绕序：整体朝外
        if (needsFlip(norm, faces)) {
            List<PartMeshData.MeshFace> flipped = new ArrayList<>(faces.size());
            for (PartMeshData.MeshFace f : faces) {
                List<Integer> ii = new ArrayList<>(f.indices());
                java.util.Collections.reverse(ii);
                List<float[]> fuv = null;
                if (f.cornerUvs() != null) {
                    fuv = new ArrayList<>(f.cornerUvs());
                    java.util.Collections.reverse(fuv);
                }
                flipped.add(new PartMeshData.MeshFace(ii, f.group(), f.uvFace(), fuv));
            }
            faces = flipped;
        }

        // 材质组与 UV 集
        Map<String, PartMeshData.MeshGroup> groups = new LinkedHashMap<>();
        String texName = hasTexture ? "base" : "";
        Set<String> groupNames = new LinkedHashSet<>();
        for (PartMeshData.MeshFace f : faces) {
            groupNames.add(f.group());
        }
        for (String g : groupNames) {
            groups.put(g, hasTexture
                    ? new PartMeshData.MeshGroup(List.of(1f, 1f, 1f, 1f), "solid", texName, textureTintFromMaterial)
                    : PartMeshData.MeshGroup.DEFAULT);
        }
        List<PartMeshData.UvFace> uvFaces = new ArrayList<>(faces.size());
        List<PartMeshData.MeshFace> finalFaces = new ArrayList<>(faces.size());
        for (int i = 0; i < faces.size(); i++) {
            PartMeshData.MeshFace f = faces.get(i);
            uvFaces.add(PartMeshData.UvFace.FULL);
            // 有逐角 uv 时仍保留 uvFace 索引（满足规范化要求）；渲染优先逐角 uv
            finalFaces.add(new PartMeshData.MeshFace(f.indices(), f.group(), i, f.cornerUvs()));
        }
        Map<String, PartMeshData.UvSet> uvSets = new LinkedHashMap<>();
        uvSets.put("default", new PartMeshData.UvSet("", uvFaces));
        Map<String, String> textures = hasTexture
                ? Map.of(texName, Base64.getEncoder().encodeToString(png))
                : Map.of();
        PartMeshData mesh = new PartMeshData(norm, finalFaces, groups, "from_fills", uvSets, "default", textures);
        if (!MeshJson.isValid(mesh)) {
            return Result.fail("invalid_mesh");
        }
        return Result.ok(mesh);
    }

    // ------------------------------------------------------------------ 内部工具

    private record RawFace(int[] vi, int[] ti, String group) {
    }

    private static double polygonArea(List<float[]> verts, PartMeshData.MeshFace f) {
        List<Integer> idx = f.indices();
        if (idx.size() < 3) {
            return 0.0;
        }
        float[] v0 = verts.get(idx.get(0));
        double area = 0.0;
        for (int i = 1; i < idx.size() - 1; i++) {
            float[] v1 = verts.get(idx.get(i));
            float[] v2 = verts.get(idx.get(i + 1));
            float[] n = cross(sub(v1, v0), sub(v2, v0));
            area += 0.5 * Math.sqrt((double) dot(n, n));
        }
        return area;
    }

    private static int parseIndex(String raw, int count) {
        if (raw == null || raw.isEmpty()) {
            return -1;
        }
        int idx = Integer.parseInt(raw);
        if (idx > 0) {
            return idx - 1 < count ? idx - 1 : -1;
        }
        if (idx < 0) {
            int real = count + idx;
            return real >= 0 && real < count ? real : -1;
        }
        return -1; // OBJ 索引从 1 开始
    }

    private static String sanitizeGroup(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length() && sb.length() < 32; i++) {
            char ch = s.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '_' || ch == '-') {
                sb.append(ch);
            } else {
                sb.append('_');
            }
        }
        return sb.toString();
    }

    private static float[] bounds(List<float[]> verts) {
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (float[] v : verts) {
            minX = Math.min(minX, v[0]);
            minY = Math.min(minY, v[1]);
            minZ = Math.min(minZ, v[2]);
            maxX = Math.max(maxX, v[0]);
            maxY = Math.max(maxY, v[1]);
            maxZ = Math.max(maxZ, v[2]);
        }
        return new float[]{minX, minY, minZ, maxX, maxY, maxZ};
    }

    /** 有向体积 > 0 表示面朝外；体积接近 0 时退化为按质心外法线判定。 */
    private static boolean needsFlip(List<float[]> verts, List<PartMeshData.MeshFace> faces) {
        double vol6 = 0.0;
        for (PartMeshData.MeshFace f : faces) {
            List<Integer> idx = f.indices();
            float[] v0 = verts.get(idx.get(0));
            for (int i = 1; i < idx.size() - 1; i++) {
                float[] v1 = verts.get(idx.get(i));
                float[] v2 = verts.get(idx.get(i + 1));
                vol6 += dot(v0, cross(v1, v2));
            }
        }
        if (Math.abs(vol6) > 1e-9) {
            return vol6 < 0.0;
        }
        double outward = 0.0;
        for (PartMeshData.MeshFace f : faces) {
            List<Integer> idx = f.indices();
            float[] v0 = verts.get(idx.get(0));
            float[] v1 = verts.get(idx.get(1));
            float[] v2 = verts.get(idx.get(2));
            float[] n = cross(sub(v1, v0), sub(v2, v0));
            float[] c = new float[]{(v0[0] + v1[0] + v2[0]) / 3f, (v0[1] + v1[1] + v2[1]) / 3f, (v0[2] + v1[2] + v2[2]) / 3f};
            outward += dot(n, c);
        }
        return outward < 0.0;
    }

    private static float[] sub(float[] a, float[] b) {
        return new float[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static float[] cross(float[] a, float[] b) {
        return new float[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static float dot(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static String r4(float v) {
        return String.format(Locale.ROOT, "%.4f", v);
    }

    /** 读取 PNG IHDR 宽高（字节 16..23 大端），非法返回 null。 */
    public static int[] pngDimensions(byte[] png) {
        if (png == null || png.length < 24 || !MeshJson.isPng(png)) {
            return null;
        }
        int w = ((png[16] & 0xFF) << 24) | ((png[17] & 0xFF) << 16) | ((png[18] & 0xFF) << 8) | (png[19] & 0xFF);
        int h = ((png[20] & 0xFF) << 24) | ((png[21] & 0xFF) << 16) | ((png[22] & 0xFF) << 8) | (png[23] & 0xFF);
        if (w <= 0 || h <= 0 || w > 8192 || h > 8192) {
            return null;
        }
        return new int[]{w, h};
    }

    /**
     * 把超出限制的 PNG 缩放到 ≤256px 且编码后 ≤64KB（客户端导入前调用；已满足直接原样返回）。
     * 使用 JDK ImageIO；失败时返回原图（由服务端/导入校验再拒绝）。
     */
    public static byte[] fitPng(byte[] png) {
        if (png == null || png.length == 0) {
            return png;
        }
        int[] wh = pngDimensions(png);
        if (wh == null) {
            return png;
        }
        if (wh[0] <= MAX_TEXTURE_DIM && wh[1] <= MAX_TEXTURE_DIM && png.length <= PartMeshData.MAX_TEXTURE_BYTES) {
            return png;
        }
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(png));
            if (src == null) {
                return png;
            }
            float scale = Math.min(1f, (float) MAX_TEXTURE_DIM / Math.max(src.getWidth(), src.getHeight()));
            byte[] best = png;
            for (int attempt = 0; attempt < 8; attempt++) {
                int w = Math.max(8, Math.round(src.getWidth() * scale));
                int h = Math.max(8, Math.round(src.getHeight() * scale));
                BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = dst.createGraphics();
                g.drawImage(src.getScaledInstance(w, h, Image.SCALE_SMOOTH), 0, 0, null);
                g.dispose();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                if (!ImageIO.write(dst, "png", out)) {
                    return png;
                }
                best = out.toByteArray();
                if (best.length <= PartMeshData.MAX_TEXTURE_BYTES) {
                    return best;
                }
                scale *= 0.75f;
            }
            return best;
        } catch (Throwable t) {
            return png;
        }
    }
}
