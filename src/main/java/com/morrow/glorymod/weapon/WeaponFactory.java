package com.morrow.glorymod.weapon;

import com.morrow.glorymod.config.GloryConfig;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.material.AttributeResolver;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.registry.ModItems;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** 成品生成：把服务端结算好的数据写进物品 DataComponent（含 M6 的形态表）。 */
public final class WeaponFactory {

    /** 形态切换动画键（与 ModularWeaponItem 的 GeckoLib triggerableAnim key 一致）。 */
    public static final String SWITCH_ANIMATION_ID = "switch";

    private WeaponFactory() {
    }

    public static ItemStack create(WeaponStats stats, List<PartState> parts,
                                   Optional<ResourceLocation> blueprintId, int revision) {
        return create(stats, parts, blueprintId, revision, Optional.empty(), "");
    }

    /** M8：可传入会话持有的蓝图与手持锚点，使成品写入蓝图声明的形态与多面体网格组件。 */
    public static ItemStack create(WeaponStats stats, List<PartState> parts,
                                   Optional<ResourceLocation> blueprintId, int revision,
                                   Optional<com.morrow.glorymod.blueprint.Blueprint> blueprint,
                                   String handAnchorPartId) {
        return create(stats, parts, blueprintId, revision, blueprint, handAnchorPartId, TransformData.IDENTITY);
    }

    public static ItemStack create(WeaponStats stats, List<PartState> parts,
                                   Optional<ResourceLocation> blueprintId, int revision,
                                   Optional<com.morrow.glorymod.blueprint.Blueprint> blueprint,
                                   String handAnchorPartId, TransformData handPoseOffset) {
        return create(stats, parts, blueprintId, revision, blueprint, handAnchorPartId, handPoseOffset, null);
    }

    /**
     * docs/60 M2（修订）：带组装阶段所选剑胚快照的成品生成。剑胚工艺系数作用于属性与形态基础，快照写入 WEAPON_BASE 组件。
     */
    public static ItemStack create(WeaponStats stats, List<PartState> parts,
                                   Optional<ResourceLocation> blueprintId, int revision,
                                   Optional<com.morrow.glorymod.blueprint.Blueprint> blueprint,
                                   String handAnchorPartId, TransformData handPoseOffset,
                                   com.morrow.glorymod.blueprint.BlueprintBase baseSnapshot) {
        ItemStack stack = new ItemStack(ModItems.MODULAR_WEAPON.get());
        double efficiency = com.morrow.glorymod.blueprint.WeaponBaseRules.efficiencyOf(baseSnapshot);
        WeaponForms forms = blueprint.isPresent()
                ? buildBlueprintForms(stats, parts, blueprint.get(), efficiency)
                : buildForms(stats, parts);
        // 攻击距离：按主形态实际模型长度（握持锚点中部 → 最远顶点），保留一位小数
        Map<String, TransformData> primaryTransforms = WeaponReach.primaryTransforms(forms, parts);
        com.morrow.glorymod.blueprint.BlueprintFormRef firstRef = blueprint.isPresent()
                && !blueprint.get().manifest().forms().isEmpty() ? blueprint.get().manifest().forms().get(0) : null;
        double reach = WeaponReach.computeForBlueprint(blueprint.orElse(null), parts, primaryTransforms,
                handAnchorPartId, firstRef == null ? null : firstRef.dual().orElse(null));
        WeaponStats finalStats = WeaponReach.withReach(stats, reach);
        stack.set(ModDataComponents.WEAPON_STATS.get(), finalStats);
        stack.set(ModDataComponents.ASSEMBLY_PROGRESS.get(),
                new AssemblyProgress(blueprintId, stats.weaponType(), List.copyOf(parts), revision));
        stack.set(ModDataComponents.WEAPON_FORMS.get(), forms);
        WeaponMeshes meshes = WeaponMeshes.fromBlueprint(blueprint.orElse(null), parts, handAnchorPartId,
                handPoseOffset, GloryData::material);
        if (meshes != null) {
            stack.set(ModDataComponents.WEAPON_MESHES.get(), meshes);
        }
        // docs/60 M2：成品携带剑胚快照（精修/形态切换重算时带入工艺系数；无剑胚则无此组件）
        if (baseSnapshot != null) {
            stack.set(ModDataComponents.WEAPON_BASE.get(), baseSnapshot);
        }
        // docs/60 M4：入鞘展示（蓝图 manifest.stowed）带到成品组件，供第三人称腰间/背后挂鞘渲染
        if (blueprint.isPresent() && blueprint.get().manifest().stowed().isPresent()) {
            stack.set(ModDataComponents.WEAPON_STOWED.get(), blueprint.get().manifest().stowed().get());
        }
        // docs/67 打刀（刃鞘武器）：成品默认出鞘；蓝图未配置入鞘展示时默认挂左腰，保证入鞘/空鞘状态可见
        if (SheathState.requiresSheath(finalStats.weaponType(), parts)) {
            stack.set(ModDataComponents.WEAPON_DRAWN.get(), true);
            if (stack.get(ModDataComponents.WEAPON_STOWED.get()) == null) {
                stack.set(ModDataComponents.WEAPON_STOWED.get(), SheathState.DEFAULT_STOWED);
            }
        }
        // 蓝图自定义 2D 物品图标：带到成品组件，物品栏/背包用平面图标渲染以降低渲染压力
        if (blueprint.isPresent()) {
            String icon = blueprint.get().manifest().iconPng();
            if (icon != null && !icon.isEmpty()) {
                stack.set(ModDataComponents.WEAPON_ICON.get(), icon);
            }
            String originName = blueprint.get().manifest().name();
            if (originName != null && !originName.isBlank()) {
                stack.set(ModDataComponents.WEAPON_BLUEPRINT_NAME.get(), originName);
            }
        }
        // docs/54-F：成品银武自动名（品质·主材类型·形态数），与蓝图名并存（来源行显示蓝图名）
        stack.set(DataComponents.CUSTOM_NAME, WeaponNaming.autoName(finalStats, parts, blueprint));
        applyDurability(stack, finalStats);
        WeaponToolComponents.applyAll(stack, finalStats, parts);
        return stack;
    }

    public static WeaponForms buildForms(WeaponStats stats, List<PartState> parts,
                                         Optional<com.morrow.glorymod.blueprint.Blueprint> blueprint) {
        // docs/54-D：有蓝图时只按蓝图声明的形态生成（forms 为空 = 仅主形态），不再回退到「数据包全部武器类型」的演示多形态
        if (blueprint.isPresent()) {
            return buildBlueprintForms(stats, parts, blueprint.get());
        }
        return buildForms(stats, parts);
    }

    /** 蓝图 manifest.forms 驱动的形态表：形态 0 用当前部件变换，其余形态优先读取 switchAnimation 末帧关键帧变换。 */
    public static WeaponForms buildBlueprintForms(WeaponStats stats, List<PartState> parts,
                                                  com.morrow.glorymod.blueprint.Blueprint bp) {
        return buildBlueprintForms(stats, parts, bp, 1.0);
    }

    /** docs/60 M2：带剑胚工艺系数的形态表（逐部件基础属性同步带上系数）。 */
    public static WeaponForms buildBlueprintForms(WeaponStats stats, List<PartState> parts,
                                                  com.morrow.glorymod.blueprint.Blueprint bp,
                                                  double materialEfficiency) {
        List<WeaponForm> forms = new ArrayList<>();
        Map<String, TransformData> current = new LinkedHashMap<>();
        for (PartState part : parts) {
            current.put(part.partId(), part.transform());
        }
        List<com.morrow.glorymod.blueprint.BlueprintFormRef> refs = bp.manifest().forms();
        int primaryIdx = 0;
        // 剑胚工艺系数：只乘材料派生项，形态继承的逐部件基础属性同样带上
        double efficiency = materialEfficiency;
        // 旧蓝图/草稿 forms 为空时只保留主形态（不允许零成本获得全部武器形态）
        if (refs.isEmpty()) {
            Map<String, Map<String, Double>> partBase =
                    AttributeResolver.resolvePartBase(parts, stats.weaponType(), stats.quality(), efficiency);
            return new WeaponForms(List.of(new WeaponForm(stats.weaponType(), SWITCH_ANIMATION_ID, Map.copyOf(current))),
                    0, Map.copyOf(partBase));
        }
        for (int i = 0; i < refs.size(); i++) {
            com.morrow.glorymod.blueprint.BlueprintFormRef ref = refs.get(i);
            Map<String, TransformData> partTransforms = new LinkedHashMap<>();
            if (i == 0) {
                partTransforms.putAll(current);
            } else {
                com.google.gson.JsonObject anim = ref.switchAnimation()
                        .map(bp.animations()::get).orElse(null);
                partTransforms.putAll(targetTransformsFromAnimation(anim, current, 35f * i));
            }
            forms.add(new WeaponForm(ref.weaponType(), SWITCH_ANIMATION_ID, Map.copyOf(partTransforms), ref.dual()));
        }
        Map<String, Map<String, Double>> partBase =
                AttributeResolver.resolvePartBase(parts, stats.weaponType(), stats.quality(), efficiency);
        return new WeaponForms(List.copyOf(forms), primaryIdx, Map.copyOf(partBase));
    }

    /** 从蓝图切换动画提取每个部件的目标变换（按 tick 排序取最大 tick 关键帧，与工作台预览 FormAnimSupport.target 完全一致）。 */
    public static Map<String, TransformData> targetTransformsFromAnimation(
            com.google.gson.JsonObject anim, Map<String, TransformData> base, float fallbackAngleDeg) {
        Map<String, TransformData> out = new LinkedHashMap<>();
        for (Map.Entry<String, TransformData> e : base.entrySet()) {
            // 无轨道的部件保持基础变换（旧版兜底 alternateTransform 35° 倾斜会导致点预览整体变歪）
            TransformData t = com.morrow.glorymod.form.FormAnimSupport.target(anim, e.getKey(), e.getValue());
            out.put(e.getKey(), TransformData.isValid(t) ? t : e.getValue());
        }
        return out;
    }

    private static TransformData parseKeyTransform(com.google.gson.JsonObject key, TransformData fallback) {
        float px = fallback.px(), py = fallback.py(), pz = fallback.pz();
        float qx = fallback.qx(), qy = fallback.qy(), qz = fallback.qz(), qw = fallback.qw();
        float sx = fallback.sx(), sy = fallback.sy(), sz = fallback.sz();
        if (key.get("pos") instanceof com.google.gson.JsonArray a && a.size() == 3) {
            px = a.get(0).getAsFloat();
            py = a.get(1).getAsFloat();
            pz = a.get(2).getAsFloat();
        }
        if (key.get("rot") instanceof com.google.gson.JsonArray a && a.size() == 4) {
            qx = a.get(0).getAsFloat();
            qy = a.get(1).getAsFloat();
            qz = a.get(2).getAsFloat();
            qw = a.get(3).getAsFloat();
        }
        if (key.get("scale") instanceof com.google.gson.JsonArray a && a.size() == 3) {
            sx = a.get(0).getAsFloat();
            sy = a.get(1).getAsFloat();
            sz = a.get(2).getAsFloat();
        }
        return new TransformData(px, py, pz, qx, qy, qz, qw, sx, sy, sz);
    }

    /** 按结算属性写入最大耐久并清空当前损伤。 */
    public static void applyDurability(ItemStack stack, WeaponStats stats) {
        int maxDamage = (int) Math.max(1.0, Math.floor(stats.attribute("durability", 1.0)));
        stack.set(DataComponents.MAX_DAMAGE, maxDamage);
        stack.set(DataComponents.DAMAGE, 0);
    }

    /**
     * 形态表：形态 0 = 当前武器类型（部件保持现有变换）；其余形态 = 数据包中其他武器类型（按 id 排序），
     * 演示规则：部件整体旋转 35°、轻微上移与缩放（属于“移动”，切换时按 movedInherit 继承）。
     * 同时记录每部件成型期基础属性（不含武器类型加成），供 FormSwitcher 继承。
     */
    public static WeaponForms buildForms(WeaponStats stats, List<PartState> parts) {
        List<WeaponForm> forms = new ArrayList<>();
        Map<String, TransformData> current = new LinkedHashMap<>();
        for (PartState part : parts) {
            current.put(part.partId(), part.transform());
        }
        forms.add(new WeaponForm(stats.weaponType(), SWITCH_ANIMATION_ID, Map.copyOf(current)));

        List<ResourceLocation> otherTypes = new ArrayList<>(GloryData.weaponTypes().keySet());
        otherTypes.remove(stats.weaponType());
        otherTypes.sort(Comparator.comparing(ResourceLocation::toString));
        for (ResourceLocation other : otherTypes) {
            Map<String, TransformData> alt = new LinkedHashMap<>();
            for (PartState part : parts) {
                alt.put(part.partId(), alternateTransform(part.transform(), 35f));
            }
            forms.add(new WeaponForm(other, SWITCH_ANIMATION_ID, Map.copyOf(alt)));
        }

        Map<String, Map<String, Double>> partBase =
                AttributeResolver.resolvePartBase(parts, stats.weaponType(), stats.quality());
        return new WeaponForms(List.copyOf(forms), 0, Map.copyOf(partBase));
    }

    /** 演示用的第二形态变换：绕 Z 轴旋转 angleDeg、上移 0.08、缩放 (0.86, 1.12, 0.86)（保持合法范围）。 */
    public static TransformData alternateTransform(TransformData t, float angleDeg) {
        double half = Math.toRadians(angleDeg / 2.0);
        float sz = (float) Math.sin(half);
        float cw = (float) Math.cos(half);
        // 四元数乘法 r(0,0,sz,cw) * t.q
        float qx = cw * t.qx() - sz * t.qy();
        float qy = cw * t.qy() + sz * t.qx();
        float qz = cw * t.qz() + sz * t.qw();
        float qw = cw * t.qw() - sz * t.qz();
        float py = Math.max(-16f, Math.min(16f, t.py() + 0.08f));
        float sx = Math.max(0.01f, Math.min(16f, t.sx() * 0.86f));
        float sy = Math.max(0.01f, Math.min(16f, t.sy() * 1.12f));
        float szs = Math.max(0.01f, Math.min(16f, t.sz() * 0.86f));
        return new TransformData(t.px(), py, t.pz(), qx, qy, qz, qw, sx, sy, szs);
    }
}
