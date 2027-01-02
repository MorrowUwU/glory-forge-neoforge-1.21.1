package com.morrow.glorymod.weapon;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.morrow.glorymod.blueprint.BlueprintStowed;
import com.morrow.glorymod.geometry.MeshJson;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.registry.ModDataComponents;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 刀鞘挂点 Socket（docs/design/69）：把「入鞘渲染 / 编辑器预览 / 后续 ES 拔刀动画 IK」共用的几何计算集中到一处。
 *
 * <p><b>坐标约定</b>：所有公开的挂点字段都在「身体局部空间」——即 {@code StowedWeaponRenderer} 在
 * {@code model.body.translateAndRotate} 之后、叠加了腰/背挂点偏移的空间：+Y 向下、-Z 向前、+X 为玩家左侧，
 * 1 单位 = 1 格。</p>
 *
 * <p><b>统一归一化</b>：手持（{@code renderByItem}）与入鞘（{@code renderStowed}）现在使用同一基准：
 * 以握持锚点部件做刚体对齐（忽略锚点自身缩放与手持姿势偏移）→ 对参与归一化的部件算包围盒 → 跨度取三轴最大 →
 * {@code uniformScale = clamp(1.05 / span, 0.02, 8)}。对带鞘武器，参与归一化的部件是<b>全部部件</b>（含鞘），
 * 这样手握刀身与插在鞘中时大小一致，拔刀交接不会跳变。入鞘渲染不再叠加 {@code handPoseOffset}（调整手持姿势只影响
 * 手持，不应移动刀在鞘里的位置；这与编辑器预览保持一致）。</p>
 */
public final class SheathSocket {

    /** 部件包围盒查询：返回 {minX,minY,minZ,maxX,maxY,maxZ}，无网格返回 null。 */
    @FunctionalInterface
    public interface BoundsLookup {
        float[] bounds(PartState part);
    }

    private SheathSocket() {
    }

    /** 挂点偏移（身体局部空间，单位格）：腰左 / 腰右 / 背后。 */
    public static float[] anchorOffset(String anchor) {
        return switch (BlueprintStowed.normalizeAnchor(anchor)) {
            case BlueprintStowed.WAIST_RIGHT -> new float[]{-0.30f, 0.62f, 0.04f};
            case BlueprintStowed.BACK -> new float[]{0.0f, 0.42f, 0.22f};
            default -> new float[]{0.30f, 0.62f, 0.04f};
        };
    }

    /** 握持锚点解析：声明 id 在部件中存在则用；否则 grip → handle → 第一个部件。 */
    public static String resolveAnchorId(List<PartState> parts, String declared) {
        if (parts == null || parts.isEmpty()) {
            return declared == null ? "" : declared;
        }
        if (declared != null && !declared.isEmpty()) {
            for (PartState p : parts) {
                if (declared.equals(p.partId())) {
                    return declared;
                }
            }
        }
        for (String slot : new String[]{"grip", "handle"}) {
            for (PartState p : parts) {
                if (slot.equals(p.slot())) {
                    return p.partId();
                }
            }
        }
        return parts.get(0).partId();
    }

    private record Basis(String anchorId, Matrix4f anchorInv, float minX, float minY, float minZ,
                         float maxX, float maxY, float maxZ, float span) {
    }

    /**
     * 归一化基准空间（锚点刚体对齐后）的包围盒与跨度。手持渲染的 uniformScale 与入鞘渲染都从这里取，
     * 保证同一把武器两种状态缩放一致。
     */
    private static Basis basis(List<PartState> parts, Map<String, TransformData> transforms,
                               String declaredAnchorId, BoundsLookup bounds) {
        if (parts == null || parts.isEmpty()) {
            return null;
        }
        String anchorId = resolveAnchorId(parts, declaredAnchorId);
        TransformData anchorTf = transformOf(parts, transforms, anchorId);
        Matrix4f anchorInv = rigid(anchorTf).invert();
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        boolean any = false;
        Vector3f tmp = new Vector3f();
        for (PartState p : parts) {
            float[] b = bounds == null ? null : bounds.bounds(p);
            if (b == null || b.length < 6) {
                continue;
            }
            Matrix4f local = new Matrix4f(anchorInv).mul(toMatrix(transformOf(parts, transforms, p.partId())));
            for (int i = 0; i < 8; i++) {
                tmp.set((i & 1) == 0 ? b[0] : b[3], (i & 2) == 0 ? b[1] : b[4], (i & 4) == 0 ? b[2] : b[5]);
                local.transformPosition(tmp);
                minX = Math.min(minX, tmp.x);
                maxX = Math.max(maxX, tmp.x);
                minY = Math.min(minY, tmp.y);
                maxY = Math.max(maxY, tmp.y);
                minZ = Math.min(minZ, tmp.z);
                maxZ = Math.max(maxZ, tmp.z);
            }
            any = true;
        }
        if (!any) {
            return null;
        }
        float span = Math.max(0.001f, Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ)));
        return new Basis(anchorId, anchorInv, minX, minY, minZ, maxX, maxY, maxZ, span);
    }

    /**
     * 供手持渲染取统一缩放基准：与入鞘渲染使用同一组部件、同一锚点对齐方式与同一包围盒跨度。
     * 无可用包围盒时返回 -1。
     */
    public static float normalizationSpan(List<PartState> parts, Map<String, TransformData> transforms,
                                          String declaredAnchorId, BoundsLookup bounds) {
        Basis b = basis(parts, transforms, declaredAnchorId, bounds);
        return b == null ? -1f : b.span();
    }

    /**
     * 刀鞘挂点解析结果。
     *
     * @param pose        入鞘渲染的「stowed 姿态 * Rz(180°) * 缩放 * 居中 * 锚点逆」矩阵（相对身体挂点偏移之后的空间，
     *                    即 {@code renderStowed} 收到的 poseStack 所用的矩阵）；与旧实现相比不再含 handPoseOffset
     * @param uniformScale 统一缩放（1.05 / span）
     * @param span         全部（或参与归一化）部件在锚点对齐空间的包围盒最大跨度
     * @param anchorId     握持锚点部件 id
     * @param gripPos      握点在身体局部空间的坐标（含腰/背挂点偏移与 stowed 平移；= 锚点部件原点）
     * @param gripRot      握点朝向（身体局部空间，已含武器竖直→身体绕 Z 180° 的翻转与 stowed 旋转）
     * @param bladeAxis    刀身方向（握点 → 刀尖，单位向量，身体局部空间）
     * @param drawDirection 拔刀时手/握点的移动方向（= -bladeAxis，单位向量，身体局部空间）
     * @param pullDistance 非鞘部件沿刀身方向的长度（身体局部空间、已归一化），握点沿 drawDirection 移动该距离后刀身完全离鞘
     */
    public record Placement(
            Matrix4f pose,
            float uniformScale,
            float span,
            String anchorId,
            Vector3f gripPos,
            Quaternionf gripRot,
            Vector3f bladeAxis,
            Vector3f drawDirection,
            float pullDistance) {

        public Matrix4f poseMatrix() {
            return new Matrix4f(pose);
        }
    }

    /**
     * 核心计算（纯几何，无 Minecraft 依赖）：渲染器、编辑器预览与验证探针共用。
     *
     * @param sheathIds 刀鞘部件 id 集合（鞘本体 + 继承鞘的子部件），用于计算拔刀行程；可为 null/空
     */
    public static Placement compute(List<PartState> parts, Map<String, TransformData> transforms,
                                    String declaredAnchorId, BlueprintStowed stowed, Set<String> sheathIds,
                                    BoundsLookup bounds) {
        if (stowed == null) {
            return null;
        }
        Basis b = basis(parts, transforms, declaredAnchorId, bounds);
        if (b == null) {
            return null;
        }
        float uniformScale = Math.max(0.02f, Math.min(8f, 1.05f / b.span()));
        float cx = (b.minX() + b.maxX()) * 0.5f;
        float cy = (b.minY() + b.maxY()) * 0.5f;
        float cz = (b.minZ() + b.maxZ()) * 0.5f;

        // 入鞘渲染矩阵：与 renderStowed 完全一致（S * T(-C) * anchorInv，外层叠 stowed 平移旋转与绕 Z 180°）
        Matrix4f root = new Matrix4f().scale(uniformScale)
                .translate(-cx, -cy, -cz)
                .mul(b.anchorInv());
        Matrix4f pose = toMatrix(stowed.transform());
        pose.mul(new Matrix4f().rotate(new Quaternionf().rotationZ((float) Math.PI)));
        pose.mul(root);

        TransformData anchorTf = transformOf(parts, transforms, b.anchorId());
        float[] ao = anchorOffset(stowed.anchor());
        Vector3f anchorOriginInPose = pose.transformPosition(
                new Vector3f(anchorTf.px(), anchorTf.py(), anchorTf.pz()), new Vector3f());
        Vector3f gripPos = new Vector3f(ao[0] + anchorOriginInPose.x, ao[1] + anchorOriginInPose.y,
                ao[2] + anchorOriginInPose.z);
        Quaternionf gripRot = rotationOf(pose);
        Vector3f bladeAxis = gripRot.transform(new Vector3f(0f, 1f, 0f), new Vector3f()).normalize();
        Vector3f drawDirection = new Vector3f(bladeAxis).negate();

        // 拔刀行程：非鞘部件在刀身方向上的投影跨度（已归一化到身体空间单位）
        float minProj = Float.POSITIVE_INFINITY;
        float maxProj = Float.NEGATIVE_INFINITY;
        Vector3f tmp = new Vector3f();
        for (PartState p : parts) {
            if (sheathIds != null && sheathIds.contains(p.partId())) {
                continue;
            }
            float[] bb = bounds == null ? null : bounds.bounds(p);
            if (bb == null || bb.length < 6) {
                continue;
            }
            Matrix4f m = new Matrix4f(pose).mul(toMatrix(transformOf(parts, transforms, p.partId())));
            for (int i = 0; i < 8; i++) {
                tmp.set((i & 1) == 0 ? bb[0] : bb[3], (i & 2) == 0 ? bb[1] : bb[4], (i & 4) == 0 ? bb[2] : bb[5]);
                m.transformPosition(tmp);
                float proj = tmp.dot(bladeAxis);
                minProj = Math.min(minProj, proj);
                maxProj = Math.max(maxProj, proj);
            }
        }
        float pullDistance;
        if (Float.isFinite(minProj) && Float.isFinite(maxProj) && maxProj - minProj > 0.02f) {
            pullDistance = maxProj - minProj;
        } else {
            pullDistance = Math.max(0.05f, b.span() * uniformScale);
        }
        return new Placement(new Matrix4f(pose), uniformScale, b.span(), b.anchorId(),
                gripPos, gripRot, bladeAxis, drawDirection, pullDistance);
    }

    // ------------------------------------------------------------------ 运行时：从成品 ItemStack 计算

    private static final int MAX_MESH_BOUNDS_CACHE = 128;
    private static final Map<String, float[]> MESH_BOUNDS_CACHE = new ConcurrentHashMap<>();

    /**
     * 从成品武器栈计算当前入鞘挂点（客户端/服务端通用，不触碰渲染缓存）。
     * 无网格、无入鞘配置或非带鞘武器（stowedOrDefault 为 null）时返回 null。
     */
    public static Placement of(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        WeaponMeshes wm = stack.get(ModDataComponents.WEAPON_MESHES.get());
        AssemblyProgress progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        BlueprintStowed stowed = SheathState.stowedOrDefault(stack);
        if (wm == null || wm.meshes().isEmpty() || progress == null || progress.parts().isEmpty() || stowed == null) {
            return null;
        }
        List<PartState> parts = progress.parts();
        WeaponForms forms = stack.get(ModDataComponents.WEAPON_FORMS.get());
        Map<String, TransformData> transforms = new LinkedHashMap<>();
        if (forms != null) {
            transforms.putAll(forms.basePartTransforms(parts));
        }
        for (PartState p : parts) {
            transforms.putIfAbsent(p.partId(), p.transform());
        }
        Set<String> sheathIds = SheathState.sheathPartIds(stack, parts);
        return compute(parts, transforms, wm.handAnchorPartId(), stowed, sheathIds, p -> boundsForPart(p, wm));
    }

    private static float[] boundsForPart(PartState part, WeaponMeshes wm) {
        String json = wm.meshes().get(part.meshId());
        if (json == null) {
            json = wm.meshes().get("meshes/" + part.partId() + ".json");
        }
        if (json == null) {
            return fallbackBounds(part);
        }
        float[] hit = MESH_BOUNDS_CACHE.get(json);
        if (hit != null) {
            return hit;
        }
        float[] parsed = null;
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            parsed = MeshJson.fromJson(root).map(PartMeshData::bounds).orElse(null);
        } catch (RuntimeException ignored) {
            // 损坏/非标准网格回退到部件尺寸
        }
        if (parsed == null) {
            parsed = fallbackBounds(part);
        }
        if (MESH_BOUNDS_CACHE.size() > MAX_MESH_BOUNDS_CACHE) {
            MESH_BOUNDS_CACHE.clear();
        }
        MESH_BOUNDS_CACHE.put(json, parsed);
        return parsed;
    }

    private static float[] fallbackBounds(PartState part) {
        List<Float> ms = part.meshSize();
        float sx = ms.size() == 3 ? ms.get(0) : 0.16f;
        float sy = ms.size() == 3 ? ms.get(1) : 0.5f;
        float sz = ms.size() == 3 ? ms.get(2) : 0.08f;
        return new float[]{-sx / 2f, -sy / 2f, -sz / 2f, sx / 2f, sy / 2f, sz / 2f};
    }

    // ------------------------------------------------------------------ 数学辅助

    private static TransformData transformOf(List<PartState> parts, Map<String, TransformData> transforms,
                                             String partId) {
        if (transforms != null) {
            TransformData t = transforms.get(partId);
            if (t != null) {
                return t;
            }
        }
        if (parts != null) {
            for (PartState p : parts) {
                if (p != null && p.partId() != null && p.partId().equals(partId) && p.transform() != null) {
                    return p.transform();
                }
            }
        }
        return TransformData.IDENTITY;
    }

    private static Matrix4f toMatrix(TransformData t) {
        Quaternionf q = new Quaternionf(t.qx(), t.qy(), t.qz(), t.qw()).normalize();
        return new Matrix4f().translate(t.px(), t.py(), t.pz()).rotate(q).scale(t.sx(), t.sy(), t.sz());
    }

    /** 仅平移+旋转（不含缩放）；对齐握持锚点只应使用刚体逆变换，避免锚点非均匀缩放扭曲整把武器。 */
    private static Matrix4f rigid(TransformData t) {
        Quaternionf q = new Quaternionf(t.qx(), t.qy(), t.qz(), t.qw()).normalize();
        return new Matrix4f().translate(t.px(), t.py(), t.pz()).rotate(q);
    }

    /** 从含均匀缩放的矩阵提取旋转四元数（JOML 的 getNormalizedRotation 不去缩放，需先按列长归一）。 */
    private static Quaternionf rotationOf(Matrix4f m) {
        float s = (float) Math.sqrt(m.m00() * m.m00() + m.m10() * m.m10() + m.m20() * m.m20());
        if (!(s > 1e-6f) || !Float.isFinite(s)) {
            return new Quaternionf();
        }
        Matrix4f rotOnly = new Matrix4f(m).scale(1f / s);
        return rotOnly.getUnnormalizedRotation(new Quaternionf()).normalize();
    }
}
