package com.morrow.glorymod.workbench;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.blueprint.BlueprintEdits;
import com.morrow.glorymod.blueprint.BlueprintException;
import com.morrow.glorymod.blueprint.BlueprintIO;
import com.morrow.glorymod.blueprint.WeaponBaseRules;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.polish.PolishState;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * 工作台会话（不可变数据；存入 BlockEntity，随方块更新包同步到客户端）。
 *
 * <p>不保存材料库存：填充/创建部件时由服务端按 {@code MaterialForms} 计算所需物品并直接从玩家背包扣除，
 * 只有已写入部件 {@link MaterialFill} 的结果留在会话里（退出 UI 不丢）。</p>
 *
 * <p>M8：可持有真实 {@link Blueprint}（持久化在 NBT 字符串字段 {@code blueprintJson} 并随 updateTag 同步客户端），
 * 此时 {@link #parts()} 由蓝图部件派生并保持 runtime fills/polish 同步；{@code handAnchorPartId} 为手持锚点部件。</p>
 */
public record WorkbenchSession(
        Optional<ResourceLocation> blueprintId,
        ResourceLocation weaponType,
        List<String> requiredSlots,
        List<PartState> parts,
        Phase phase,
        int revision,
        Optional<Blueprint> blueprint,
        String handAnchorPartId,
        TransformData handPoseOffset,
        Optional<ResourceLocation> baseId
) {

    public enum Phase {
        EDITING, MAZE
    }

    public static final ResourceLocation DEFAULT_WEAPON_TYPE = ResourceLocation.fromNamespaceAndPath("glory_forge", "sword");

    /** 兼容 M3-M7 的 6 参数构造器（无内嵌蓝图）。 */
    public WorkbenchSession(Optional<ResourceLocation> blueprintId, ResourceLocation weaponType,
                            List<String> requiredSlots, List<PartState> parts, Phase phase, int revision) {
        this(blueprintId, weaponType, requiredSlots, parts, phase, revision, Optional.empty(), "");
    }

    /** 兼容 9 参数构造器（docs/60 M2 修订：组装阶段选择的剑胚默认为空）。 */
    public WorkbenchSession(Optional<ResourceLocation> blueprintId, ResourceLocation weaponType,
                            List<String> requiredSlots, List<PartState> parts, Phase phase, int revision,
                            Optional<Blueprint> blueprint, String handAnchorPartId, TransformData handPoseOffset) {
        this(blueprintId, weaponType, requiredSlots, parts, phase, revision, blueprint, handAnchorPartId, handPoseOffset, Optional.empty());
    }

    /** 兼容 8 参数构造器（手部姿态偏移默认 IDENTITY）。 */
    public WorkbenchSession(Optional<ResourceLocation> blueprintId, ResourceLocation weaponType,
                            List<String> requiredSlots, List<PartState> parts, Phase phase, int revision,
                            Optional<Blueprint> blueprint, String handAnchorPartId) {
        this(blueprintId, weaponType, requiredSlots, parts, phase, revision, blueprint, handAnchorPartId, TransformData.IDENTITY, Optional.empty());
    }

    public WorkbenchSession {
        handAnchorPartId = handAnchorPartId == null ? "" : handAnchorPartId;
        blueprint = blueprint == null ? Optional.empty() : blueprint;
        handPoseOffset = sanitizeHandPoseOffset(handPoseOffset);
        baseId = baseId == null ? Optional.empty() : baseId;
    }

    /** 手部姿态偏移只允许平移+旋转（缩放恒为 1），防止手部模型被缩放。 */
    public static TransformData sanitizeHandPoseOffset(TransformData t) {
        if (t == null || !TransformData.isValid(t)) {
            return TransformData.IDENTITY;
        }
        return new TransformData(t.px(), t.py(), t.pz(), t.qx(), t.qy(), t.qz(), t.qw(), 1f, 1f, 1f);
    }

    private static final Codec<Phase> PHASE_CODEC = Codec.STRING.xmap(
            name -> {
                try {
                    return Phase.valueOf(name);
                } catch (IllegalArgumentException e) {
                    return Phase.EDITING;
                }
            },
            Phase::name);

    private static final Codec<Blueprint> BLUEPRINT_JSON_CODEC = Codec.STRING.comapFlatMap(
            s -> BlueprintIO.fromJsonString(s)
                    .map(DataResult::success)
                    .orElseGet(() -> DataResult.error(() -> "invalid embedded blueprint json")),
            bp -> {
                try {
                    return BlueprintIO.toJsonString(bp);
                } catch (BlueprintException e) {
                    throw new IllegalStateException("Cannot encode embedded blueprint: " + e.getMessage(), e);
                }
            });

    // 旧存档里可能带有已废弃的 materialStockMb 字段：RecordCodecBuilder 解码时忽略未知字段，无需迁移。
    public static final Codec<WorkbenchSession> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.optionalFieldOf("blueprintId").forGetter(WorkbenchSession::blueprintId),
            ResourceLocation.CODEC.optionalFieldOf("weaponType", DEFAULT_WEAPON_TYPE).forGetter(WorkbenchSession::weaponType),
            Codec.STRING.listOf().optionalFieldOf("requiredSlots", List.of("blade")).forGetter(WorkbenchSession::requiredSlots),
            PartState.CODEC.listOf().optionalFieldOf("parts", List.of()).forGetter(WorkbenchSession::parts),
            PHASE_CODEC.optionalFieldOf("phase", Phase.EDITING).forGetter(WorkbenchSession::phase),
            Codec.INT.optionalFieldOf("revision", 0).forGetter(WorkbenchSession::revision),
            BLUEPRINT_JSON_CODEC.optionalFieldOf("blueprint").forGetter(WorkbenchSession::blueprint),
            Codec.STRING.optionalFieldOf("handAnchorPartId", "").forGetter(WorkbenchSession::handAnchorPartId),
            TransformData.CODEC.optionalFieldOf("handPoseOffset", TransformData.IDENTITY).forGetter(WorkbenchSession::handPoseOffset),
            ResourceLocation.CODEC.optionalFieldOf("base").forGetter(WorkbenchSession::baseId)
    ).apply(instance, WorkbenchSession::new));

    /** 演示部件 id：标准方块刀身（无蓝图的空工作台兼容原型）。 */
    public static final String DEMO_PART_ID = "blade";

    public static final WorkbenchSession EMPTY = new WorkbenchSession(
            Optional.empty(), DEFAULT_WEAPON_TYPE, List.of(), List.of(), Phase.EDITING, 0, Optional.empty(), "");

    /** docs/60 M2（修订）：设置组装阶段选用的剑胚 id（null/空 = 不选剑胚）。类型校验由调用方/服务端负责。 */
    public WorkbenchSession withBaseId(ResourceLocation newBaseId) {
        Optional<ResourceLocation> next = newBaseId == null ? Optional.empty() : Optional.of(newBaseId);
        if (next.equals(baseId)) {
            return this;
        }
        return new WorkbenchSession(blueprintId, weaponType, requiredSlots, parts, phase, revision + 1,
                blueprint, handAnchorPartId, handPoseOffset, next);
    }

    public WorkbenchSession withDemoPart() {
        if (!parts.isEmpty()) {
            return this;
        }
        PartState demo = new PartState(
                DEMO_PART_ID,
                "blade",
                ResourceLocation.fromNamespaceAndPath("glory_forge", "standard_blade"),
                "cube",
                1000,
                List.of(),
                List.of(),
                TransformData.IDENTITY,
                false);
        List<PartState> next = new ArrayList<>(parts);
        next.add(demo);
        List<String> req = requiredSlots.isEmpty() ? List.of("blade") : requiredSlots;
        return new WorkbenchSession(blueprintId, weaponType, req, List.copyOf(next), phase, revision + 1, blueprint, handAnchorPartId, handPoseOffset, baseId);
    }

    /**
     * 安装新蓝图并同步派生 PartState 列表（rev + 1，回到 EDITING 由调用方保证阶段）。
     * 手持锚点默认跟随 grip（握柄）：若旧锚点为空/失效，或旧锚点本来就在跟随默认值（如之前只有剑刃、随后新增握柄），
     * 自动切到新的默认握柄；玩家手动指定的非默认锚点保持不变。
     */
    public WorkbenchSession withBlueprint(Blueprint bp, List<PartState> newParts) {
        final String prevAnchor = handAnchorPartId;
        String oldDefault = defaultHandAnchorId(parts);
        String newDefault = defaultHandAnchorId(newParts);
        boolean prevValid = !prevAnchor.isEmpty() && newParts.stream().anyMatch(p -> p.partId().equals(prevAnchor));
        String anchor;
        if (!prevValid) {
            anchor = newDefault;
        } else if (prevAnchor.equals(oldDefault)) {
            anchor = newDefault;
        } else {
            anchor = prevAnchor;
        }
        Optional<ResourceLocation> nextBase = baseId.filter(id -> WeaponBaseRules.resolveSelected(Optional.of(id), bp.manifest().primaryWeaponType()) != null);
        return new WorkbenchSession(Optional.of(bp.manifest().id()), bp.manifest().primaryWeaponType(),
                List.copyOf(bp.manifest().requiredSlots()), List.copyOf(newParts), phase, revision + 1,
                Optional.of(bp), anchor, handPoseOffset, nextBase);
    }

    public WorkbenchSession withHandAnchor(String partId) {
        String clean = partId == null ? "" : partId;
        if (!clean.isEmpty() && part(clean) == null) {
            return this;
        }
        return new WorkbenchSession(blueprintId, weaponType, requiredSlots, parts, phase, revision + 1, blueprint, clean, handPoseOffset, baseId);
    }

    public WorkbenchSession withHandPoseOffset(TransformData offset) {
        return new WorkbenchSession(blueprintId, weaponType, requiredSlots, parts, phase, revision + 1,
                blueprint, handAnchorPartId, sanitizeHandPoseOffset(offset), baseId);
    }

    /** 默认手持锚点：优先 grip（握柄），其次 handle，否则首个部件；空部件列表返回空串。 */
    public static String defaultHandAnchorId(List<PartState> parts) {
        if (parts == null || parts.isEmpty()) {
            return "";
        }
        for (String preferredSlot : new String[]{"grip", "handle"}) {
            for (PartState p : parts) {
                if (preferredSlot.equals(p.slot())) {
                    return p.partId();
                }
            }
        }
        return parts.get(0).partId();
    }

    private static String defaultHandAnchor(List<PartState> parts) {
        return defaultHandAnchorId(parts);
    }

    public PartState part(String partId) {
        for (PartState part : parts) {
            if (part.partId().equals(partId)) {
                return part;
            }
        }
        return null;
    }

    public Optional<WorkbenchSession> withPartTransform(String partId, TransformData transform) {
        if (part(partId) == null || transform == null) {
            return Optional.empty();
        }
        Optional<Blueprint> nextBp = blueprint;
        List<PartState> next;
        if (blueprint.isPresent() && TransformData.isValid(transform)) {
            nextBp = BlueprintEdits.withPartTransform(blueprint.get(), partId, transform).or(() -> blueprint);
            next = nextBp.map(bp -> BlueprintEdits.toPartStates(bp, parts)).orElse(List.copyOf(parts));
        } else {
            next = new ArrayList<>(parts.size());
            for (PartState part : parts) {
                if (part.partId().equals(partId)) {
                    TransformData ot = part.transform();
                    boolean scaleChanged = Math.abs(transform.sx() - ot.sx()) > 1e-5f
                            || Math.abs(transform.sy() - ot.sy()) > 1e-5f
                            || Math.abs(transform.sz() - ot.sz()) > 1e-5f;
                    if (scaleChanged && part.meshSize() != null && part.meshSize().size() == 3) {
                        float msx = part.meshSize().get(0), msy = part.meshSize().get(1), msz = part.meshSize().get(2);
                        long mb = Math.round((double) msx * msy * msz * Math.abs(transform.sx() * transform.sy() * transform.sz())
                                * BlueprintEdits.MB_PER_M3);
                        int budget = (int) Math.max(1L, Math.min((long) BlueprintEdits.MAX_BUDGET_MB, mb));
                        next.add(part.withTransform(transform).withBudgetMb(budget));
                    } else {
                        next.add(part.withTransform(transform));
                    }
                } else {
                    next.add(part);
                }
            }
        }
        return Optional.of(new WorkbenchSession(blueprintId, weaponType, requiredSlots, List.copyOf(next),
                phase, revision + 1, nextBp, handAnchorPartId, handPoseOffset, baseId));
    }

    /**
     * 向部件写入一次材料填充（材料已由服务端在调用前从玩家背包扣除）。
     * 同材料 + 同形态 + 同 group（含都为 null）的填充合并体积。
     * 部件不存在 / materialId 为空 / 非正体积 / 超过剩余预算 → empty。
     */
    public Optional<WorkbenchSession> withPartFill(String partId, ResourceLocation materialId, int volumeMb,
                                                   String group, String form) {
        if (partId == null || materialId == null || volumeMb <= 0) {
            return Optional.empty();
        }
        int index = -1;
        for (int i = 0; i < parts.size(); i++) {
            if (parts.get(i).partId().equals(partId)) {
                index = i;
                break;
            }
        }
        if (index < 0) {
            return Optional.empty();
        }
        PartState part = parts.get(index);
        if (volumeMb > part.remainingMb()) {
            return Optional.empty();
        }
        List<MaterialFill> fills = new ArrayList<>(part.fills());
        boolean merged = false;
        for (int i = 0; i < fills.size(); i++) {
            MaterialFill f = fills.get(i);
            if (f.materialId().equals(materialId) && Objects.equals(f.group(), group) && Objects.equals(f.form(), form)) {
                fills.set(i, new MaterialFill(f.materialId(), f.volumeMb() + volumeMb, f.group(), f.form()));
                merged = true;
                break;
            }
        }
        if (!merged) {
            fills.add(new MaterialFill(materialId, volumeMb, group, form));
        }
        List<PartState> nextParts = new ArrayList<>(parts);
        nextParts.set(index, part.withFills(List.copyOf(fills)));
        return Optional.of(new WorkbenchSession(blueprintId, weaponType, requiredSlots, List.copyOf(nextParts),
                phase, revision + 1, blueprint, handAnchorPartId, handPoseOffset, baseId));
    }

    public Optional<WorkbenchSession> withPartPolish(String partId, PolishState polish) {
        if (polish == null) {
            return Optional.empty();
        }
        List<PartState> next = new ArrayList<>(parts.size());
        boolean found = false;
        for (PartState part : parts) {
            if (part.partId().equals(partId)) {
                next.add(part.withPolish(polish));
                found = true;
            } else {
                next.add(part);
            }
        }
        if (!found) {
            return Optional.empty();
        }
        return Optional.of(new WorkbenchSession(blueprintId, weaponType, requiredSlots, List.copyOf(next),
                phase, revision + 1, blueprint, handAnchorPartId, handPoseOffset, baseId));
    }

    public Optional<WorkbenchSession> withReplacedPart(String partId, PartState newPart) {
        if (partId == null || newPart == null || !partId.equals(newPart.partId())) {
            return Optional.empty();
        }
        List<PartState> next = new ArrayList<>(parts.size());
        boolean found = false;
        for (PartState part : parts) {
            if (part.partId().equals(partId)) {
                next.add(newPart);
                found = true;
            } else {
                next.add(part);
            }
        }
        if (!found) {
            return Optional.empty();
        }
        return Optional.of(new WorkbenchSession(blueprintId, weaponType, requiredSlots, List.copyOf(next),
                phase, revision + 1, blueprint, handAnchorPartId, handPoseOffset, baseId));
    }

    public WorkbenchSession withPhase(Phase newPhase) {
        if (newPhase == phase) {
            return this;
        }
        return new WorkbenchSession(blueprintId, weaponType, requiredSlots, parts, newPhase, revision + 1,
                blueprint, handAnchorPartId, handPoseOffset, baseId);
    }

    /** 成型后清空所有部件填充（材料已在填充时消耗，防止用同一批填充重复组装复制属性）。 */
    public WorkbenchSession withClearedFills() {
        List<PartState> next = new ArrayList<>(parts.size());
        for (PartState p : parts) {
            next.add(p.withFills(List.of()));
        }
        return new WorkbenchSession(blueprintId, weaponType, requiredSlots, List.copyOf(next), Phase.EDITING,
                revision + 1, blueprint, handAnchorPartId, handPoseOffset, baseId);
    }
    /** 替换指定部件的全部材料填充计划（用于锻造台“设定本部件材料”，不扣背包，组装时一次性扣料）。 */
    public Optional<WorkbenchSession> withPartMaterialFills(String partId, List<MaterialFill> newFills) {
        if (partId == null || newFills == null) {
            return Optional.empty();
        }
        int total = 0;
        for (MaterialFill f : newFills) {
            if (f == null || f.materialId() == null || f.volumeMb() <= 0) {
                return Optional.empty();
            }
            total += f.volumeMb();
        }
        int idx = -1;
        for (int i = 0; i < parts.size(); i++) {
            if (parts.get(i).partId().equals(partId)) {
                idx = i;
                break;
            }
        }
        if (idx < 0 || total > parts.get(idx).budgetMb()) {
            return Optional.empty();
        }
        List<PartState> next = new ArrayList<>(parts);
        next.set(idx, parts.get(idx).withFills(List.copyOf(newFills)));
        List<PartState> immutable = List.copyOf(next);
        Optional<Blueprint> nb = blueprint.map(bp -> BlueprintEdits.syncBlueprintFromParts(bp, immutable));
        return Optional.of(new WorkbenchSession(blueprintId, weaponType, requiredSlots, immutable,
                phase, revision + 1, nb, handAnchorPartId, handPoseOffset, baseId));
    }
}
