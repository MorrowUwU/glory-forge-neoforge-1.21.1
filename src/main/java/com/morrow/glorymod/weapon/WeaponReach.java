package com.morrow.glorymod.weapon;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.geometry.MeshJson;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.registry.ModDataComponents;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 武器攻击距离（{@code reach} 属性）计算（纯函数，服务端权威）：
 *
 * <ul>
 *   <li>以<b>握持锚点部件中部</b>（锚点网格包围盒中心，经该形态下的部件变换后的位置）为起点；</li>
 *   <li>取当前形态所有部件网格顶点中距起点最远的距离（模型实际长度，单位：格/米）；</li>
 *   <li>结果四舍五入保留一位小数（{@code round1}）。</li>
 * </ul>
 *
 * <p>无网格时回退到部件 {@code meshSize} 包围盒的 8 个角点；缺省锚点回退 grip → handle → 首个部件。</p>
 */
public final class WeaponReach {

    /** 写入 WeaponStats.attributes 的攻击距离属性键（保存模型长度，单位格）。 */
    public static final String ATTR = "reach";
    /** 模型长度参考值默认 1.0 格：不超过该长度的武器保持原版攻击距离。 */
    public static final double DEFAULT_REFERENCE_LENGTH = 1.0;
    /** 原版玩家实体交互距离默认 3.0 格。 */
    public static final double DEFAULT_ENTITY_INTERACTION_RANGE = 3.0;

    private WeaponReach() {
    }

    /** 原版玩家实体交互距离基准（TOML entityInteractionRangeBase，默认 3.0）。 */
    public static double entityRangeBase() {
        try {
            return com.morrow.glorymod.config.GloryConfig.STAT_ENTITY_INTERACTION_RANGE_BASE.get();
        } catch (Throwable ignored) {
            return DEFAULT_ENTITY_INTERACTION_RANGE;
        }
    }

    /** 模型长度参考值（TOML reachReferenceLength，默认 1.0 格）。 */
    public static double referenceLength() {
        try {
            return Math.max(0.0, com.morrow.glorymod.config.GloryConfig.STAT_REACH_REFERENCE_LENGTH.get());
        } catch (Throwable ignored) {
            return DEFAULT_REFERENCE_LENGTH;
        }
    }

    /**
     * 模型长度 → 原版实体交互距离修饰量：{@code max(0, 模型长度 − 参考长度)}（保留一位小数）。
     * 短于参考长度的武器不再被扣到原版基准以下，只有超出参考长度的部分才 1:1 加到原版攻击距离上。
     */
    public static double reachModifierAmount(double modelReach) {
        if (!Double.isFinite(modelReach)) {
            return 0.0;
        }
        return round1(Math.max(0.0, modelReach - referenceLength()));
    }

    /** 模型长度 → 面板实际攻击距离（格）= 原版基础 + 超出参考长度的部分。 */
    public static double effectiveReach(double modelReach) {
        if (!Double.isFinite(modelReach)) {
            return 0.0;
        }
        return round1(entityRangeBase() + reachModifierAmount(modelReach));
    }

    public static double round1(double v) {
        if (!Double.isFinite(v)) {
            return 0.0;
        }
        double r = Math.round(v * 10.0) / 10.0;
        return r == 0.0 ? 0.0 : r;
    }

    /** 返回带 reach 属性的新 WeaponStats（其他字段保持不变）。 */
    public static WeaponStats withReach(WeaponStats stats, double reach) {
        if (stats == null) {
            return null;
        }
        LinkedHashMap<String, Double> attrs = new LinkedHashMap<>(stats.attributes());
        attrs.put(ATTR, round1(Math.max(0.0, reach)));
        return new WeaponStats(Map.copyOf(attrs), stats.abilities(), stats.weaponType(), stats.quality());
    }

    /** 主形态（形态 0）各部件变换表；缺该部件时回退部件当前变换。 */
    public static Map<String, TransformData> primaryTransforms(WeaponForms forms, List<PartState> parts) {
        Map<String, TransformData> out = new LinkedHashMap<>();
        Map<String, TransformData> form0 = forms != null && forms.forms() != null && !forms.forms().isEmpty()
                ? forms.forms().get(0).partTransforms() : Map.of();
        if (parts != null) {
            for (PartState p : parts) {
                out.put(p.partId(), form0.getOrDefault(p.partId(), p.transform()));
            }
        }
        return out;
    }

    /** 当前形态各部件变换表；缺该部件时回退部件当前变换。 */
    public static Map<String, TransformData> currentTransforms(WeaponForms forms, List<PartState> parts) {
        Map<String, TransformData> out = new LinkedHashMap<>();
        WeaponForm cur = forms != null ? forms.currentForm() : null;
        Map<String, TransformData> map = cur != null ? cur.partTransforms() : Map.of();
        if (parts != null) {
            for (PartState p : parts) {
                out.put(p.partId(), map.getOrDefault(p.partId(), p.transform()));
            }
        }
        return out;
    }

    /** 由蓝图网格计算当前形态攻击距离（组装时用）。 */
    public static double computeForBlueprint(Blueprint bp, List<PartState> parts,
                                             Map<String, TransformData> transforms, String anchorPartId) {
        return computeForBlueprint(bp, parts, transforms, anchorPartId, null);
    }

    /** docs/60 M5：双持形态只按右手组模型长度计算（左手组不参与攻击距离），锚点也忽略左手组部件。 */
    public static double computeForBlueprint(Blueprint bp, List<PartState> parts,
                                             Map<String, TransformData> transforms, String anchorPartId,
                                             DualWield dual) {
        java.util.Set<String> excluded = dual == null ? java.util.Set.of() : dual.offhandSet();
        return computeReach(parts, transforms, anchorPartId, part -> {
            if (bp == null || part == null) {
                return null;
            }
            JsonObject json = bp.meshes().get(part.meshId());
            if (json == null) {
                json = bp.meshes().get("meshes/" + part.partId() + ".json");
            }
            return json == null ? null : MeshJson.fromJson(json).orElse(null);
        }, excluded);
    }

    /** 由成品物品内嵌的 WEAPON_MESHES 组件计算指定变换下的攻击距离（形态切换/精修时用）。 */
    public static double computeForStack(ItemStack stack, List<PartState> parts, Map<String, TransformData> transforms) {
        return computeForStack(stack, parts, transforms, null);
    }

    /** docs/60 M5：双持形态只按右手组计算攻击距离。 */
    public static double computeForStack(ItemStack stack, List<PartState> parts, Map<String, TransformData> transforms,
                                         DualWield dual) {
        WeaponMeshes wm = stack == null ? null : stack.get(ModDataComponents.WEAPON_MESHES.get());
        String anchor = wm == null ? "" : wm.handAnchorPartId();
        return computeReach(parts, transforms, anchor, part -> {
            if (wm == null || part == null) {
                return null;
            }
            String json = wm.meshes().get(part.meshId());
            if (json == null) {
                json = wm.meshes().get("meshes/" + part.partId() + ".json");
            }
            if (json == null) {
                return null;
            }
            try {
                return MeshJson.fromJson(JsonParser.parseString(json).getAsJsonObject()).orElse(null);
            } catch (RuntimeException e) {
                return null;
            }
        }, dual == null ? java.util.Set.of() : dual.offhandSet());
    }

    /** 核心计算：锚点网格中心为起点，到所有部件最远顶点的距离，保留一位小数。 */
    public static double computeReach(List<PartState> parts, Map<String, TransformData> transforms,
                                      String anchorPartId, Function<PartState, PartMeshData> meshProvider) {
        return computeReach(parts, transforms, anchorPartId, meshProvider, java.util.Set.of());
    }

    /**
     * 核心计算（可排除部件，docs/60 M5 双持左手组）：被排除部件不参与攻击距离，也不作为锚点候选；
     * 若全部部件均被排除，回退为不排除（避免空集异常）。
     */
    public static double computeReach(List<PartState> parts, Map<String, TransformData> transforms,
                                      String anchorPartId, Function<PartState, PartMeshData> meshProvider,
                                      java.util.Set<String> excludedIds) {
        if (parts == null || parts.isEmpty()) {
            return 0.0;
        }
        java.util.Set<String> excluded = excludedIds == null ? java.util.Set.of() : excludedIds;
        if (!excluded.isEmpty()) {
            List<PartState> remain = new java.util.ArrayList<>();
            for (PartState p : parts) {
                if (!excluded.contains(p.partId())) {
                    remain.add(p);
                }
            }
            if (remain.isEmpty()) {
                excluded = java.util.Set.of();
            } else {
                parts = remain;
            }
        }
        String anchorId = resolveAnchorId(parts, anchorPartId, excluded);
        PartState anchorPart = null;
        for (PartState p : parts) {
            if (p.partId().equals(anchorId)) {
                anchorPart = p;
                break;
            }
        }
        if (anchorPart == null) {
            anchorPart = parts.get(0);
        }
        Vector3f origin = anchorCenter(anchorPart, transforms, meshProvider);
        double maxDistSq = 0.0;
        for (PartState part : parts) {
            if (excluded.contains(part.partId()) || com.morrow.glorymod.material.SlotRoles.isSheath(part)) {
                continue;
            }
            TransformData tf = transforms != null ? transforms.getOrDefault(part.partId(), part.transform()) : part.transform();
            PartMeshData mesh = meshProvider != null ? meshProvider.apply(part) : null;
            if (mesh != null && !mesh.vertices().isEmpty()) {
                for (float[] v : mesh.vertices()) {
                    Vector3f w = transformPoint(tf, v[0], v[1], v[2]);
                    maxDistSq = Math.max(maxDistSq, w.distanceSquared(origin));
                }
            } else {
                float[] b = fallbackBounds(part);
                for (int cx = 0; cx < 2; cx++) {
                    for (int cy = 0; cy < 2; cy++) {
                        for (int cz = 0; cz < 2; cz++) {
                            Vector3f w = transformPoint(tf, cx == 0 ? b[0] : b[3], cy == 0 ? b[1] : b[4],
                                    cz == 0 ? b[2] : b[5]);
                            maxDistSq = Math.max(maxDistSq, w.distanceSquared(origin));
                        }
                    }
                }
            }
        }
        return round1(Math.sqrt(maxDistSq));
    }

    /** 锚点解析：声明的锚点部件优先，其次 grip / handle 槽位，最后首个部件。 */
    public static String resolveAnchorId(List<PartState> parts, String declared) {
        return resolveAnchorId(parts, declared, java.util.Set.of());
    }

    /** 锚点解析（排除集合内部件不参与候选，docs/60 M5 双持左手组）。 */
    public static String resolveAnchorId(List<PartState> parts, String declared, java.util.Set<String> excludedIds) {
        if (parts == null || parts.isEmpty()) {
            return "";
        }
        java.util.Set<String> excluded = excludedIds == null ? java.util.Set.of() : excludedIds;
        if (declared != null && !declared.isEmpty() && !excluded.contains(declared)) {
            for (PartState p : parts) {
                if (declared.equals(p.partId()) && !com.morrow.glorymod.material.SlotRoles.isSheath(p)) {
                    return declared;
                }
            }
        }
        for (String slot : new String[]{"grip", "handle"}) {
            for (PartState p : parts) {
                if (!excluded.contains(p.partId()) && slot.equals(p.slot())
                        && !com.morrow.glorymod.material.SlotRoles.isSheath(p)) {
                    return p.partId();
                }
            }
        }
        for (PartState p : parts) {
            if (!excluded.contains(p.partId()) && !com.morrow.glorymod.material.SlotRoles.isSheath(p)) {
                return p.partId();
            }
        }
        return parts.get(0).partId();
    }

    private static Vector3f anchorCenter(PartState anchor, Map<String, TransformData> transforms,
                                         Function<PartState, PartMeshData> meshProvider) {
        PartMeshData mesh = meshProvider != null ? meshProvider.apply(anchor) : null;
        float[] b = mesh != null ? mesh.bounds() : fallbackBounds(anchor);
        float cx = (b[0] + b[3]) * 0.5f;
        float cy = (b[1] + b[4]) * 0.5f;
        float cz = (b[2] + b[5]) * 0.5f;
        TransformData tf = transforms != null ? transforms.getOrDefault(anchor.partId(), anchor.transform()) : anchor.transform();
        return transformPoint(tf, cx, cy, cz);
    }

    /** 应用部件变换（平移 × 旋转 × 缩放）：先缩放本地坐标，再旋转，再平移。 */
    public static Vector3f transformPoint(TransformData tf, float x, float y, float z) {
        TransformData t = tf == null ? TransformData.IDENTITY : tf;
        Quaternionf q = new Quaternionf(t.qx(), t.qy(), t.qz(), t.qw());
        if (q.lengthSquared() < 1e-12f) {
            q.identity();
        } else {
            q.normalize();
        }
        Vector3f v = new Vector3f(x * t.sx(), y * t.sy(), z * t.sz());
        q.transform(v);
        v.add(t.px(), t.py(), t.pz());
        return v;
    }

    private static float[] fallbackBounds(PartState part) {
        List<Float> ms = part.meshSize();
        float sx = ms != null && ms.size() == 3 && ms.get(0) != null && ms.get(0) > 0f ? ms.get(0) : 0.16f;
        float sy = ms != null && ms.size() == 3 && ms.get(1) != null && ms.get(1) > 0f ? ms.get(1) : 0.5f;
        float sz = ms != null && ms.size() == 3 && ms.get(2) != null && ms.get(2) > 0f ? ms.get(2) : 0.08f;
        return new float[]{-sx / 2f, -sy / 2f, -sz / 2f, sx / 2f, sy / 2f, sz / 2f};
    }
}
