package com.morrow.glorymod.geometry;

import java.util.ArrayList;
import java.util.List;

/**
 * 烘焙后的部件渲染网格（纯数据，可被编辑器 PartSceneObject 与游戏内武器渲染器共同消费）。
 *
 * <p>所有面统一输出为四顶点 quad（三角形以第 4 顶点重复第 3 顶点输出，GPU 上退化为三角形）；
 * 法线、UV（已按 rect + rot 展开）与材质组 tint 分离存放；实际贴图由渲染层按 group 与 fills 解析。</p>
 */
public record BakedPartMesh(List<BakedQuad> quads, String uvAtlas) {

    public record BakedQuad(
            float[] xs, float[] ys, float[] zs,
            float nx, float ny, float nz,
            float[] us, float[] vs,
            String group,
            float[] tint
    ) {
        public BakedQuad {
            xs = xs.clone();
            ys = ys.clone();
            zs = zs.clone();
            us = us.clone();
            vs = vs.clone();
            tint = tint.clone();
        }
    }

    public BakedPartMesh {
        quads = List.copyOf(quads);
        uvAtlas = uvAtlas == null ? "" : uvAtlas;
    }

    public static BakedPartMesh bake(PartMeshData mesh) {
        List<BakedQuad> out = new ArrayList<>();
        for (PartMeshData.MeshFace face : mesh.faces()) {
            List<Integer> idx = face.indices();
            float[] normal = MeshOps.faceNormal(mesh, face);
            if (normal == null) {
                normal = new float[]{0f, 1f, 0f};
            }
            PartMeshData.MeshGroup mg = mesh.groups().getOrDefault(face.group(), PartMeshData.MeshGroup.DEFAULT);
            float[] tint = {mg.tint().get(0), mg.tint().get(1), mg.tint().get(2), mg.tint().get(3)};
            boolean cornerUv = face.hasCornerUvs();
            List<float[]> rawCorners = face.cornerUvs();
            PartMeshData.UvFace uv = mesh.uvOf(face);
            float[] ru = rotatedU(uv);
            float[] rv = rotatedV(uv);

            if (idx.size() == 4) {
                float[] xs = new float[4], ys = new float[4], zs = new float[4];
                for (int c = 0; c < 4; c++) {
                    float[] v = mesh.vertices().get(idx.get(c));
                    xs[c] = v[0];
                    ys[c] = v[1];
                    zs[c] = v[2];
                }
                float[] us = cornerUv ? cornerU(rawCorners, 0, 0) : ru;
                float[] vs = cornerUv ? cornerV(rawCorners, 0, 0) : rv;
                out.add(new BakedQuad(xs, ys, zs, normal[0], normal[1], normal[2], us, vs, face.group(), tint));
            } else {
                // 扇形三角剖分为退化 quad：(0, i, i+1, i+1)；逐角 UV 存在时按对应角取，否则取旋转后 quad 的 (0,1,3) 三角
                for (int i = 1; i < idx.size() - 1; i++) {
                    int[] vi = {idx.get(0), idx.get(i), idx.get(i + 1), idx.get(i + 1)};
                    int[] ci = {0, i, i + 1, i + 1};
                    int[] uvi = {0, 1, 3, 3};
                    float[] xs = new float[4], ys = new float[4], zs = new float[4];
                    float[] us = new float[4], vs = new float[4];
                    for (int c = 0; c < 4; c++) {
                        float[] v = mesh.vertices().get(vi[c]);
                        xs[c] = v[0];
                        ys[c] = v[1];
                        zs[c] = v[2];
                        if (cornerUv) {
                            float[] cu = rawCorners.get(ci[c]);
                            us[c] = cu[0];
                            vs[c] = cu[1];
                        } else {
                            us[c] = ru[uvi[c]];
                            vs[c] = rv[uvi[c]];
                        }
                    }
                    out.add(new BakedQuad(xs, ys, zs, normal[0], normal[1], normal[2], us, vs, face.group(), tint));
                }
            }
        }
        return new BakedPartMesh(out, mesh.activeUv().atlas());
    }

    private static float[] cornerU(List<float[]> corners, int idx, int comp) {
        float[] out = new float[corners.size()];
        for (int c = 0; c < corners.size(); c++) {
            out[c] = corners.get(c)[0];
        }
        return out;
    }

    private static float[] cornerV(List<float[]> corners, int idx, int comp) {
        float[] out = new float[corners.size()];
        for (int c = 0; c < corners.size(); c++) {
            out[c] = corners.get(c)[1];
        }
        return out;
    }

    /** 面 uv 对应的旋转后 quad 四角 UV（u 数组，顺序：左下、右下、右上、左上）。 */
    private static float[] rotatedU(PartMeshData.UvFace uv) {
        float u0 = uv.u0(), u1 = uv.u1();
        return switch (uv.rot()) {
            case 90 -> new float[]{u1, u1, u0, u0};
            case 180 -> new float[]{u1, u0, u0, u1};
            case 270 -> new float[]{u0, u0, u1, u1};
            default -> new float[]{u0, u1, u1, u0};
        };
    }

    private static float[] rotatedV(PartMeshData.UvFace uv) {
        float v0 = uv.v0(), v1 = uv.v1();
        return switch (uv.rot()) {
            case 90 -> new float[]{v1, v0, v0, v1};
            case 180 -> new float[]{v0, v0, v1, v1};
            case 270 -> new float[]{v0, v1, v1, v0};
            default -> new float[]{v1, v1, v0, v0};
        };
    }
}
