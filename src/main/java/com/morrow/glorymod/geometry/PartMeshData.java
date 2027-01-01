package com.morrow.glorymod.geometry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 部件网格数据（纯 Java / Gson 层，无客户端渲染依赖，服务端校验与编辑器共用）。
 *
 * <p>对应 meshes/&lt;id&gt;.json 中三块独立数据：{@code mesh}（顶点/面/材质组/UV 引用）、
 * {@code materials}（材质组样式与 from_fills 绑定）、{@code uv}（UV 集与 atlas，face.uvFace 指向 activeSet.faces 下标）。</p>
 *
 * <p>M8 不变式：active UV 集的 {@code faces} 长度始终 ≥ 所有 face.uvFace 引用（标准操作后恰好等于 faces.size()，且 uvFace == 下标），
 * 这样 UV 编辑只改 {@code uv} 块，不动顶点与面拓扑。</p>
 */
public record PartMeshData(
        List<float[]> vertices,
        List<MeshFace> faces,
        Map<String, MeshGroup> groups,
        String binding,
        Map<String, UvSet> uvSets,
        String activeUvSet,
        Map<String, String> textures
) {

    public static final int MAX_VERTICES = 2048;
    public static final int MAX_FACES = 2048;
    public static final float MAX_COORD = 16f;
    /** 单张内嵌贴图（base64 前原始 PNG 字节）上限（docs/60 M6）。 */
    public static final int MAX_TEXTURE_BYTES = 64 * 1024;
    /** 单个网格内嵌贴图总量上限。 */
    public static final int MAX_TOTAL_TEXTURE_BYTES = 512 * 1024;

    /** 兼容旧 6 参构造（无内嵌贴图）。 */
    public PartMeshData(List<float[]> vertices, List<MeshFace> faces, Map<String, MeshGroup> groups,
                        String binding, Map<String, UvSet> uvSets, String activeUvSet) {
        this(vertices, faces, groups, binding, uvSets, activeUvSet, Map.of());
    }

    public PartMeshData {
        List<float[]> vCopy = new ArrayList<>(vertices.size());
        for (float[] v : vertices) {
            vCopy.add(new float[]{v[0], v[1], v[2]});
        }
        vertices = List.copyOf(vCopy);
        faces = List.copyOf(faces);
        groups = Map.copyOf(groups);
        binding = binding == null || binding.isBlank() ? "from_fills" : binding;
        uvSets = Map.copyOf(uvSets);
        activeUvSet = activeUvSet == null || activeUvSet.isBlank() ? "default" : activeUvSet;
        textures = textures == null ? Map.of() : Map.copyOf(textures);
    }

    /**
     * 网格面：cornerUvs 非空时与 indices 等长，表示逐角 uv（外部导入 OBJ 的 vt）；为 null 时沿用
     * 现有 {@code uvFace → UvSet.rect + rot} 材料图集模式（旧 JSON 完全兼容）。
     */
    public record MeshFace(List<Integer> indices, String group, int uvFace, List<float[]> cornerUvs) {
        public MeshFace {
            indices = List.copyOf(indices);
            group = group == null || group.isBlank() ? "body" : group;
            if (cornerUvs != null) {
                if (cornerUvs.size() != indices.size()) {
                    cornerUvs = null;
                } else {
                    List<float[]> copy = new ArrayList<>(cornerUvs.size());
                    boolean valid = true;
                    for (float[] uv : cornerUvs) {
                        if (uv == null || uv.length < 2 || !Float.isFinite(uv[0]) || !Float.isFinite(uv[1])) {
                            valid = false;
                            break;
                        }
                        copy.add(new float[]{uv[0], uv[1]});
                    }
                    cornerUvs = valid ? List.copyOf(copy) : null;
                }
            }
        }

        /** 兼容旧 3 参构造（无逐角 uv）。 */
        public MeshFace(List<Integer> indices, String group, int uvFace) {
            this(indices, group, uvFace, null);
        }

        public boolean hasCornerUvs() {
            return cornerUvs != null && cornerUvs.size() == indices.size() && !cornerUvs.isEmpty();
        }

        public MeshFace withGroup(String newGroup) {
            return new MeshFace(indices, newGroup, uvFace, cornerUvs);
        }

        public MeshFace withUvFace(int newUvFace) {
            return new MeshFace(indices, group, newUvFace, cornerUvs);
        }
    }

    /**
     * 材质组外观策略（docs/60 M6）：
     * <ul>
     *   <li>{@code texture} 为空 = 材料染色（现状）；</li>
     *   <li>{@code texture} 非空 + {@code tintFromMaterial=true} = 自带贴图 + 材料色调乘色（默认导入策略）；</li>
     *   <li>{@code texture} 非空 + {@code tintFromMaterial=false} = 仅自带贴图（换材只改数值）。</li>
     * </ul>
     */
    public record MeshGroup(List<Float> tint, String renderLayer, String texture, boolean tintFromMaterial) {
        public MeshGroup {
            if (tint == null || tint.size() != 4) {
                tint = List.of(1f, 1f, 1f, 1f);
            } else {
                tint = List.copyOf(tint);
            }
            renderLayer = renderLayer == null || renderLayer.isBlank() ? "solid" : renderLayer;
            texture = texture == null ? "" : texture.trim();
        }

        /** 兼容旧 2 参构造（材料染色外观）。 */
        public MeshGroup(List<Float> tint, String renderLayer) {
            this(tint, renderLayer, "", true);
        }

        public boolean hasEmbeddedTexture() {
            return !texture.isEmpty();
        }

        public static final MeshGroup DEFAULT = new MeshGroup(List.of(1f, 1f, 1f, 1f), "solid");
    }

    public record UvFace(List<Float> rect, int rot) {
        public UvFace {
            rect = List.copyOf(rect);
        }

        public static final UvFace FULL = new UvFace(List.of(0f, 0f, 1f, 1f), 0);
        public static final UvFace DEFAULT_TILE = new UvFace(List.of(0f, 0f, 0.25f, 0.25f), 0);

        public float u0() {
            return rect.get(0);
        }

        public float v0() {
            return rect.get(1);
        }

        public float u1() {
            return rect.get(2);
        }

        public float v1() {
            return rect.get(3);
        }
    }

    public record UvSet(String atlas, List<UvFace> faces) {
        public UvSet {
            atlas = atlas == null ? "" : atlas;
            faces = List.copyOf(faces);
        }
    }

    public UvSet activeUv() {
        UvSet set = uvSets.get(activeUvSet);
        if (set == null) {
            set = new UvSet("", List.of());
        }
        return set;
    }

    public UvFace uvOf(MeshFace face) {
        List<UvFace> list = activeUv().faces();
        if (face.uvFace() >= 0 && face.uvFace() < list.size()) {
            return list.get(face.uvFace());
        }
        return UvFace.FULL;
    }

    /** 本地坐标轴对齐包围盒 [minX, minY, minZ, maxX, maxY, maxZ]；无顶点时全 0。 */
    public float[] bounds() {
        if (vertices.isEmpty()) {
            return new float[6];
        }
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (float[] v : vertices) {
            minX = Math.min(minX, v[0]);
            minY = Math.min(minY, v[1]);
            minZ = Math.min(minZ, v[2]);
            maxX = Math.max(maxX, v[0]);
            maxY = Math.max(maxY, v[1]);
            maxZ = Math.max(maxZ, v[2]);
        }
        return new float[]{minX, minY, minZ, maxX, maxY, maxZ};
    }

    /** 本地包围盒尺寸 [w, h, d]。 */
    public float[] size() {
        float[] b = bounds();
        return new float[]{Math.max(0f, b[3] - b[0]), Math.max(0f, b[4] - b[1]), Math.max(0f, b[5] - b[2])};
    }

    public PartMeshData withVertices(List<float[]> newVertices) {
        return new PartMeshData(newVertices, faces, groups, binding, uvSets, activeUvSet, textures);
    }

    public PartMeshData withFaces(List<MeshFace> newFaces) {
        return new PartMeshData(vertices, newFaces, groups, binding, uvSets, activeUvSet, textures);
    }

    public PartMeshData withGroups(Map<String, MeshGroup> newGroups) {
        return new PartMeshData(vertices, faces, newGroups, binding, uvSets, activeUvSet, textures);
    }

    public PartMeshData withUvSets(Map<String, UvSet> newUvSets, String newActiveSet) {
        return new PartMeshData(vertices, faces, groups, binding, newUvSets, newActiveSet, textures);
    }

    public PartMeshData withTextures(Map<String, String> newTextures) {
        return new PartMeshData(vertices, faces, groups, binding, uvSets, activeUvSet, newTextures);
    }

    /** 标准方块几何：8 顶点、6 四边形面（默认 uvFace = 0..5），默认 UV 集含 6 个十字排布 UV 格。 */
    public static PartMeshData cube(float w, float h, float d, String atlas) {
        float hw = w / 2f, hh = h / 2f, hd = d / 2f;
        List<float[]> verts = List.of(
                new float[]{-hw, -hh, -hd}, new float[]{hw, -hh, -hd},
                new float[]{hw, hh, -hd}, new float[]{-hw, hh, -hd},
                new float[]{-hw, -hh, hd}, new float[]{hw, -hh, hd},
                new float[]{hw, hh, hd}, new float[]{-hw, hh, hd});
        // 法线朝外（CCW 从外部看）：+Z, -Z, +X, -X, +Y, -Y
        List<MeshFace> faces = List.of(
                new MeshFace(List.of(4, 5, 6, 7), "body", 0),
                new MeshFace(List.of(1, 0, 3, 2), "body", 1),
                new MeshFace(List.of(5, 1, 2, 6), "body", 2),
                new MeshFace(List.of(0, 4, 7, 3), "body", 3),
                new MeshFace(List.of(7, 6, 2, 3), "body", 4),
                new MeshFace(List.of(0, 1, 5, 4), "body", 5));
        Map<String, MeshGroup> groups = new LinkedHashMap<>();
        groups.put("body", MeshGroup.DEFAULT);
        UvSet set = new UvSet(atlas == null ? "" : atlas, defaultCubeUvFaces());
        Map<String, UvSet> sets = new LinkedHashMap<>();
        sets.put("default", set);
        return new PartMeshData(verts, faces, groups, "from_fills", sets, "default");
    }

    /** 6 个默认 UV 格：2x3 网格切分（每格 0.5 x 0.333）。 */
    public static List<UvFace> defaultCubeUvFaces() {
        List<UvFace> list = new ArrayList<>(6);
        for (int i = 0; i < 6; i++) {
            int col = i % 2;
            int row = i / 2;
            float u0 = col * 0.5f;
            float v0 = row / 3f;
            list.add(new UvFace(List.of(round4(u0), round4(v0), round4(u0 + 0.5f), round4(v0 + 1f / 3f)), 0));
        }
        return list;
    }

    public static float round4(float v) {
        return Math.round(v * 10000f) / 10000f;
    }
}
