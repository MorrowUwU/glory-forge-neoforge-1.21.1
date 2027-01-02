package com.morrow.glorymod.geometry;

import com.morrow.glorymod.part.TransformData;
import java.util.ArrayList;
import java.util.List;

/**
 * 部件渲染空间工具（docs/71）：把部件自身的缩放（以及预览所需的旋转）烘焙进网格顶点，
 * 让基础网格与铭文/宝石/瑕疵/光泽等「面局部」图层始终处于同一坐标系。
 *
 * <p>背景：蓝图里部件可带任意非均匀缩放（TransformData.sx/sy/sz，例如只拉长握柄或压扁刀身）。
 * 旧实现用带缩放的位姿矩阵绘制，网格被拉伸的同时，铭文/宝石/瑕疵等按网格局部面基构建的贴花
 * 也被父级非均匀缩放一并拉扁/拉长（铭文变形）；而工艺界面的 3D 预览只画原始网格、完全忽略部件的
 * 平移/旋转/缩放，于是预览与成品实际外观不一致。现在统一为：</p>
 * <ul>
 *   <li>武器/手持/入鞘/双持实际渲染：缩放烘焙进网格（{@link #scaleMesh}），位姿只用平移+旋转，
 *       图层与网格同处缩放后的坐标系 → 贴花不变形；</li>
 *   <li>工艺界面预览、编辑器场景：把完整的线性变换（旋转+缩放）烘焙进显示网格
 *       （{@link #bakeDisplay}），与部件在武器中的实际形状一致。</li>
 * </ul>
 * 拓扑、面索引、UV 与内嵌贴图完全保留，因此面索引+面内 (u,v) 定位的铭文/宝石不会错位。
 */
public final class PartRenderSpace {

    /** 烘焙后的渲染网格（原始/未变换网格或变换后网格）。 */
    public record RenderMesh(PartMeshData data, BakedPartMesh baked) {
    }

    private PartRenderSpace() {
    }

    /** 三个缩放轴是否均为 1（容差内）。 */
    public static boolean isUnitScale(float sx, float sy, float sz) {
        return Math.abs(sx - 1f) <= 1e-5f && Math.abs(sy - 1f) <= 1e-5f && Math.abs(sz - 1f) <= 1e-5f;
    }

    private static boolean validScale(float sx, float sy, float sz) {
        return Float.isFinite(sx) && Float.isFinite(sy) && Float.isFinite(sz)
                && sx > 1e-4f && sy > 1e-4f && sz > 1e-4f
                && sx <= 16f && sy <= 16f && sz <= 16f;
    }

    private static boolean isIdentityQuat(float qx, float qy, float qz, float qw) {
        float len = (float) Math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw);
        if (!(len > 1e-6f) || !Float.isFinite(len)) {
            return true;
        }
        float nx = qx / len, ny = qy / len, nz = qz / len, nw = qw / len;
        return Math.abs(nx) <= 1e-5f && Math.abs(ny) <= 1e-5f && Math.abs(nz) <= 1e-5f
                && Math.abs(Math.abs(nw) - 1f) <= 1e-5f;
    }

    /** 变换是否只是平移（旋转为单位四元数且缩放为 1）：此时网格可以原样使用。 */
    public static boolean isVisualIdentity(TransformData tf) {
        return tf == null || (isIdentityQuat(tf.qx(), tf.qy(), tf.qz(), tf.qw())
                && isUnitScale(tf.sx(), tf.sy(), tf.sz()));
    }

    /**
     * 仅缩放（绕原点）并烘焙进顶点；单位缩放或非法/越界时返回原网格（同一实例）。
     * 用于实际渲染：位姿只保留平移+旋转，图层与网格同在缩放后的部件局部空间。
     */
    public static PartMeshData scaleMesh(PartMeshData raw, float sx, float sy, float sz) {
        if (raw == null || isUnitScale(sx, sy, sz) || !validScale(sx, sy, sz)) {
            return raw;
        }
        return transformVertices(raw, 0f, 0f, 0f, 1f, sx, sy, sz);
    }

    /** 缩放烘焙后的渲染网格（含重烘焙法线）；无效时返回原 {@code raw}/{@code rawBaked}。 */
    public static RenderMesh scaleRenderMesh(PartMeshData raw, BakedPartMesh rawBaked, float sx, float sy, float sz) {
        PartMeshData scaled = scaleMesh(raw, sx, sy, sz);
        if (scaled == raw) {
            return new RenderMesh(raw, rawBaked);
        }
        return new RenderMesh(scaled, BakedPartMesh.bake(scaled));
    }

    /**
     * 把完整线性变换（先按四元数旋转、再按轴缩放；平移忽略）烘焙进顶点，用于预览/编辑器显示。
     * 单位变换返回原网格；失败回退原网格。
     */
    public static PartMeshData bakeDisplay(PartMeshData raw, TransformData tf) {
        if (raw == null || isVisualIdentity(tf)) {
            return raw;
        }
        float qx = tf.qx(), qy = tf.qy(), qz = tf.qz(), qw = tf.qw();
        float len = (float) Math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw);
        if (!(len > 1e-6f) || !Float.isFinite(len)) {
            return raw;
        }
        qx /= len;
        qy /= len;
        qz /= len;
        qw /= len;
        if (!validScale(tf.sx(), tf.sy(), tf.sz())) {
            return raw;
        }
        return transformVertices(raw, qx, qy, qz, qw, tf.sx(), tf.sy(), tf.sz());
    }

    /** 预览/编辑器显示用渲染网格：旋转+缩放烘焙进顶点并重烘焙。 */
    public static RenderMesh displayMesh(PartMeshData raw, TransformData tf) {
        if (raw == null) {
            return null;
        }
        PartMeshData shown = bakeDisplay(raw, tf);
        if (shown == raw) {
            return new RenderMesh(raw, BakedPartMesh.bake(raw));
        }
        return new RenderMesh(shown, BakedPartMesh.bake(shown));
    }

    /** 先旋转（四元数，已归一化）再按轴缩放；结果异常/越界时返回原网格。 */
    private static PartMeshData transformVertices(PartMeshData raw, float qx, float qy, float qz, float qw,
                                                  float sx, float sy, float sz) {
        List<float[]> verts = new ArrayList<>(raw.vertices().size());
        for (float[] v : raw.vertices()) {
            float x = v[0], y = v[1], z = v[2];
            float rx = x, ry = y, rz = z;
            if (!isIdentityQuat(qx, qy, qz, qw)) {
                float tx = 2f * (qy * z - qz * y);
                float ty = 2f * (qz * x - qx * z);
                float tz = 2f * (qx * y - qy * x);
                rx = x + qw * tx + (qy * tz - qz * ty);
                ry = y + qw * ty + (qz * tx - qx * tz);
                rz = z + qw * tz + (qx * ty - qy * tx);
            }
            rx *= sx;
            ry *= sy;
            rz *= sz;
            if (!Float.isFinite(rx) || !Float.isFinite(ry) || !Float.isFinite(rz)
                    || Math.abs(rx) > 4096f || Math.abs(ry) > 4096f || Math.abs(rz) > 4096f) {
                return raw;
            }
            verts.add(new float[]{rx, ry, rz});
        }
        return raw.withVertices(verts);
    }
}
