package com.morrow.glorymod.blueprint;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.form.FormAnimSupport;
import com.morrow.glorymod.geometry.MeshJson;
import com.morrow.glorymod.geometry.MeshOps;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.geometry.PartShape;
import com.morrow.glorymod.geometry.PartShapeParams;
import com.morrow.glorymod.geometry.PartShapes;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartConfig;
import com.morrow.glorymod.part.PartLink;
import com.morrow.glorymod.part.PartSizes;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.util.Vec3f;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/**
 * 蓝图编辑器纯函数集合（M8）：新建蓝图、部件增删/重命名/改父文件夹、预算/槽位/浮空属性、
 * 端口连接、形态增删、以及蓝图与运行时 {@link PartState} 列表的双向同步。
 *
 * <p>全部返回新 {@link Blueprint}，不修改入参；所有校验失败返回 {@link Optional#empty()}。</p>
 */
public final class BlueprintEdits {

    public static final int MAX_PARTS = 100;
    public static final int MAX_BUDGET_MB = 100_000;
    /** 几何体积折算系数：1 m³ 对应 10,000 mb（0.306m 立方体约 288mb，与默认初始体积一致）。预算由几何直接计算并四舍五入取整。 */
    public static final float MB_PER_M3 = 10_000f;

    private BlueprintEdits() {
    }

    public static boolean isValidPartId(String id) {
        return id != null && id.matches("[A-Za-z0-9_-]{1,64}");
    }

    public static boolean isValidSlot(String slot) {
        return slot != null && slot.matches("[A-Za-z0-9_-]{1,32}");
    }

    // ------------------------------------------------------------------ 创建

    /** 新建空蓝图：初始 0 部件（Blender 式从零建模），必需槽位取核心槽位（主核心槽位 + grip，每个核心槽位只允许一个部件）。 */
    public static Blueprint createEmpty(ResourceLocation blueprintId, String name, ResourceLocation weaponType) {
        WeaponTypeDef wt = GloryData.weaponType(weaponType);
        List<String> core = wt != null ? new ArrayList<>(wt.effectiveCoreSlots()) : new ArrayList<>(List.of("blade", "grip"));
        Map<String, ResourceLocation> slotTemplates = new LinkedHashMap<>();
        if (wt != null) {
            for (String s : wt.effectiveSlots()) {
                ResourceLocation tpl = findTemplateForSlot(s);
                if (tpl != null) {
                    slotTemplates.put(s, tpl);
                }
            }
            // docs/67：刀鞘槽位仅对核心槽位声明 sheath 的武器类型（打刀）开放，不再给所有武器加 sheath 模板
        }
        BlueprintManifest manifest = new BlueprintManifest(
                BlueprintMigrations.CURRENT_VERSION, blueprintId, name == null || name.isBlank() ? "新图纸" : name,
                "player", weaponType, List.of(new BlueprintFormRef(weaponType, weaponType, Optional.empty())),
                slotTemplates, core, List.of(), "");
        return new Blueprint(manifest, List.of(), new LinkedHashMap<>(), new LinkedHashMap<>());
    }

    /** 新建蓝图：按武器类型核心槽位优先生成 1~2 个初始标准方块部件（相连，必需槽位含 grip）。 */
    public static Blueprint createStarter(ResourceLocation blueprintId, String name, ResourceLocation weaponType) {
        WeaponTypeDef wt = GloryData.weaponType(weaponType);
        List<String> slots = new ArrayList<>();
        if (wt != null) {
            for (String s : wt.effectiveCoreSlots()) {
                if (isValidSlot(s) && !slots.contains(s)) {
                    slots.add(s);
                }
            }
            // 默认第二个部件优先握柄（浮空基准/手持锚点），其余槽位随后
            if (isValidSlot("grip") && !slots.contains("grip")) {
                slots.add("grip");
            }
            for (String s : wt.effectiveSlots()) {
                if (isValidSlot(s) && !slots.contains(s)) {
                    slots.add(s);
                }
            }
        }
        if (slots.isEmpty()) {
            slots = List.of("blade", "grip");
        }
        int count = Math.min(slots.size(), Math.max(2, wt != null ? wt.effectiveCoreSlots().size() : 2));

        List<PartEntry> parts = new ArrayList<>();
        List<String> partPaths = new ArrayList<>();
        Map<String, ResourceLocation> slotTemplates = new LinkedHashMap<>();
        Map<String, JsonObject> meshes = new LinkedHashMap<>();

        String firstPartId = null;
        for (int i = 0; i < count; i++) {
            String slot = slots.get(i);
            ResourceLocation tplId = findTemplateForSlot(slot);
            PartTemplateDef tpl = tplId != null ? GloryData.partTemplate(tplId) : null;
            String partId = uniqueId(bpIds(parts), sanitizePartId(slot, i));
            int budget = firstBudget(tpl);
            float[] size = cubeSizeOf(tpl);
            String meshPath = "meshes/" + partId + ".json";
            List<BlueprintPort> ports = defaultPorts(tpl, size);
            TransformData tf = i == 0
                    ? new TransformData(0f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f)
                    : placementBelow(parts.get(0).part(), size);

            List<BlueprintLink> links = new ArrayList<>();
            if (i > 0 && firstPartId != null) {
                BlueprintPart parent = parts.get(0).part();
                String myPort = firstPortId(ports, "base");
                String parentPort = findTargetPort(parent, "top");
                links.add(new BlueprintLink(myPort, firstPartId, parentPort));
                parent = withLinkIfAbsent(parent, new BlueprintLink(parentPort, partId, myPort));
                parts.set(0, new PartEntry(parts.get(0).path(), parent));
            }
            BlueprintPart part = new BlueprintPart(partId, slot, tplId != null ? tplId : defaultTemplateId(), meshPath,
                    budget, tpl != null && tpl.allowFloating(), List.of(), toBlueprintTransform(tf), ports, links);
            parts.add(new PartEntry("parts/" + partId + ".json", part));
            partPaths.add("parts/" + partId + ".json");
            slotTemplates.put(slot, part.template());
            meshes.put(meshPath, MeshJson.cubeJson(partId, size[0], size[1], size[2], ""));
            if (firstPartId == null) {
                firstPartId = partId;
            }
        }

        LinkedHashSet<String> requiredSet = new LinkedHashSet<>();
        if (wt != null) {
            // 必需槽位 = 该类型全部核心槽位（如重锤还要求 mace_core，即使初始模板只自动创建前两件）
            requiredSet.addAll(wt.effectiveCoreSlots());
        } else if (firstPartId != null) {
            requiredSet.add(parts.get(0).part().slot());
        }
        List<String> required = List.copyOf(requiredSet);
        BlueprintManifest manifest = new BlueprintManifest(
                BlueprintMigrations.CURRENT_VERSION, blueprintId, name == null ? "Blueprint" : name,
                "player", weaponType, List.of(new BlueprintFormRef(weaponType, weaponType, Optional.empty())),
                slotTemplates, required, partPaths, "");
        Blueprint bp = new Blueprint(manifest, parts, meshes, new LinkedHashMap<>());
        return syncBlueprintFromParts(bp, toPartStates(bp, List.of()));
    }

    /** 把现有会话部件（如演示部件）升级为蓝图结构（每部件一个标准方块 mesh）。 */
    public static Blueprint fromPartStates(List<PartState> states, ResourceLocation id, String name,
                                           ResourceLocation weaponType, List<String> requiredSlots) {
        List<PartEntry> parts = new ArrayList<>();
        List<String> paths = new ArrayList<>();
        Map<String, JsonObject> meshes = new LinkedHashMap<>();
        Map<String, ResourceLocation> slotTemplates = new LinkedHashMap<>();
        Set<String> used = new HashSet<>();

        for (PartState ps : states) {
            String pid = uniqueId(used, sanitizePartId(ps.partId(), parts.size()));
            used.add(pid);
            String meshPath = "meshes/" + pid + ".json";
            float[] size = PartSizes.templateCubeSize(ps);
            PartTemplateDef tpl = GloryData.partTemplate(ps.templateId());
            List<BlueprintPort> ports = defaultPorts(tpl, size);
            List<BlueprintLink> links = new ArrayList<>();
            for (PartLink l : ps.links()) {
                links.add(new BlueprintLink(l.port(), l.toPart(), l.toPort()));
            }
            List<BlueprintFill> fills = new ArrayList<>();
            for (MaterialFill f : ps.fills()) {
                fills.add(new BlueprintFill(f.materialId(), f.volumeMb(), Optional.ofNullable(f.group()), Optional.ofNullable(f.form())));
            }
            BlueprintPart part = new BlueprintPart(pid, ps.slot(), ps.templateId(), meshPath, ps.budgetMb(),
                    ps.allowFloating(), fills, toBlueprintTransform(ps.transform()), ports, links).withConfig(ps.config());
            parts.add(new PartEntry("parts/" + pid + ".json", part));
            paths.add("parts/" + pid + ".json");
            slotTemplates.put(pid.equals(ps.partId()) ? ps.slot() : part.slot(), part.template());
            meshes.put(meshPath, MeshJson.cubeJson(pid, size[0], size[1], size[2], ""));
        }
        // 去重后再建立有效链接（过滤重命名导致的失效引用）
        Set<String> finalIds = new HashSet<>();
        for (PartEntry e : parts) {
            finalIds.add(e.part().id());
        }
        List<PartEntry> cleaned = new ArrayList<>();
        for (PartEntry e : parts) {
            List<BlueprintLink> validLinks = e.part().links().stream()
                    .filter(l -> finalIds.contains(l.to()) && !l.to().equals(e.part().id()))
                    .toList();
            cleaned.add(new PartEntry(e.path(), e.part().withLinks(validLinks)));
        }
        BlueprintManifest manifest = new BlueprintManifest(
                BlueprintMigrations.CURRENT_VERSION, id, name, "player", weaponType,
                List.of(new BlueprintFormRef(weaponType, weaponType, Optional.empty())),
                slotTemplates, requiredSlots == null ? List.of() : List.copyOf(requiredSlots), paths, "");
        return new Blueprint(manifest, cleaned, meshes, new LinkedHashMap<>());
    }

    // ------------------------------------------------------------------ 部件增删改

    /**
     * 新建部件（标准方块多面体 mesh）。parentId 指定所属父部件文件夹；connectToPartId 非空时自动建立端口链接
     * （未指定时若有父部件连父部件，否则在已有非浮空根部件存在时连第一个非浮空部件，避免 DISCONNECTED）。
     */
    public static Optional<Blueprint> addPart(Blueprint bp, String partId, String slot, ResourceLocation templateId,
                                              int budgetMb, Optional<String> parentId, float[] size,
                                              Optional<String> connectToPartId) {
        return addPart(bp, partId, slot, templateId, budgetMb, parentId, size, connectToPartId, null);
    }

    /**
     * 新建部件（按 {@link PartShapeParams} 生成网格）。方形沿用旧逻辑：按 budgetMb 等比缩放初始方块（长宽比取自 size）；
     * 其它形状（斜角方形/棱锥/平面/圆形/圆柱/圆筒/圆锥/球形/圆环）按参数生成确定网格，忽略 budgetMb，
     * 体积预算由生成网格的几何体积自动计算。
     */
    public static Optional<Blueprint> addPart(Blueprint bp, String partId, String slot, ResourceLocation templateId,
                                              int budgetMb, Optional<String> parentId, float[] size,
                                              Optional<String> connectToPartId, PartShapeParams shapeParams) {
        PartShape shape = shapeParams != null ? shapeParams.shape() : PartShape.CUBE;
        boolean cube = shape == PartShape.CUBE;
        if (bp == null || bp.parts().size() >= MAX_PARTS || !isValidPartId(partId) || !isValidSlot(slot)
                || templateId == null || (cube && (budgetMb <= 0 || budgetMb > MAX_BUDGET_MB))) {
            return Optional.empty();
        }
        // docs/67：只有核心槽位声明 sheath 的武器类型（打刀）才允许添加刀鞘部件
        if (!com.morrow.glorymod.material.SheathRules.slotAllowedForType(bp.manifest().primaryWeaponType(), slot)) {
            return Optional.empty();
        }
        if (isCoreSlotConflict(bp, null, slot)) {
            return Optional.empty();
        }
        if (bp.partById(partId).isPresent()) {
            return Optional.empty();
        }
        PartTemplateDef tpl = GloryData.partTemplate(templateId);
        float[] geomSize;
        JsonObject meshJson;
        if (cube) {
            float[] aspectSize = size != null && size.length == 3 ? sanitizeSize(size) : cubeSizeOf(tpl);
            // 初始几何体积按请求的 budgetMb 折算：保持给定长宽比不变，等比缩放使几何体积正好对应初始预算（此后预算完全由几何决定）
            float targetVolM3 = Math.max(1, Math.min(MAX_BUDGET_MB, budgetMb)) / MB_PER_M3;
            double aspectVol = (double) aspectSize[0] * aspectSize[1] * aspectSize[2];
            float scaleToBudget = aspectVol > 1e-9
                    ? (float) Math.cbrt(targetVolM3 / aspectVol) : 1f;
            geomSize = sanitizeSize(new float[]{aspectSize[0] * scaleToBudget, aspectSize[1] * scaleToBudget, aspectSize[2] * scaleToBudget});
            meshJson = MeshJson.cubeJson(partId, geomSize[0], geomSize[1], geomSize[2], "");
        } else {
            PartMeshData generated = PartShapes.build(shapeParams, "").orElse(null);
            if (generated == null) {
                return Optional.empty();
            }
            float[] b = generated.size();
            geomSize = sanitizeSize(new float[]{Math.max(0.01f, b[0]), Math.max(0.01f, b[1]), Math.max(0.01f, b[2])});
            meshJson = MeshJson.toJson(partId, generated);
        }
        float[] cubeSize = geomSize;
        int partBudget = cube ? budgetMb : 1;
        Optional<String> safeParent = parentId != null ? parentId : Optional.empty();
        Optional<String> safeConnect = connectToPartId != null ? connectToPartId : Optional.empty();
        Optional<BlueprintPart> anchorPart = safeConnect
                .filter(id -> bp.partById(id).isPresent())
                .map(id -> bp.partById(id).orElseThrow());

        String effectiveParent = safeParent.filter(id -> bp.partById(id).isPresent()).orElse(null);
        if (effectiveParent == null && safeParent.isPresent()) {
            return Optional.empty(); // 明确指定的父部件不存在 → 拒绝
        }

        String meshPath = "meshes/" + partId + ".json";
        List<BlueprintPort> ports = defaultPorts(tpl, cubeSize);
        BlueprintPart parentForPos = effectiveParent != null ? bp.partById(effectiveParent).orElseThrow() : null;
        TransformData tf;
        if (parentForPos != null) {
            tf = touchingBelow(bp, parentForPos, cubeSize);
        } else if (anchorPart.isPresent()) {
            tf = touchingBelow(bp, anchorPart.get(), cubeSize);
        } else if (!bp.parts().isEmpty()) {
            tf = touchingBeside(bp, bp.parts().get(bp.parts().size() - 1).part(), cubeSize);
        } else {
            tf = new TransformData(0f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f);
        }

        PartConfig initialConfig = new PartConfig(defaultPaletteColor(bp.parts().size()), "all", List.of());
        BlueprintPart part = new BlueprintPart(partId, slot, templateId, meshPath, partBudget,
                tpl != null && tpl.allowFloating(), List.of(), toBlueprintTransform(tf), ports, List.of(),
                Optional.ofNullable(effectiveParent)).withConfig(initialConfig);

        // 自动端口链接：显式 connectTo > 父部件 > 第一个非浮空根部件
        String targetId = safeConnect.filter(id -> bp.partById(id).isPresent()).orElse(null);
        if (targetId == null) {
            targetId = effectiveParent;
        }
        if (targetId == null) {
            targetId = bp.parts().stream()
                    .map(e -> e.part())
                    .filter(p -> !p.allowFloating())
                    .map(BlueprintPart::id)
                    .findFirst().orElse(null);
        }
        List<BlueprintPart> updated = new ArrayList<>();
        for (PartEntry e : bp.parts()) {
            BlueprintPart p = e.part();
            if (p.id().equals(targetId) && !targetId.equals(part.id())) {
                String myPort = firstPortId(part.ports(), "base");
                String targetPort = findTargetPort(p, "top");
                part = part.withLinks(appendLinkIfAbsent(part.links(), new BlueprintLink(myPort, targetId, targetPort)));
                p = withLinkIfAbsent(p, new BlueprintLink(targetPort, part.id(), myPort));
            }
            updated.add(p);
        }
        List<PartEntry> entries = new ArrayList<>(toEntries(updated));
        entries.add(new PartEntry("parts/" + part.id() + ".json", part));

        List<String> paths = new ArrayList<>(bp.manifest().parts());
        paths.add("parts/" + part.id() + ".json");
        Map<String, ResourceLocation> slotTemplates = new LinkedHashMap<>(bp.manifest().slotTemplates());
        slotTemplates.putIfAbsent(slot, templateId);
        Map<String, JsonObject> meshes = new LinkedHashMap<>(bp.meshes());
        meshes.put(meshPath, meshJson);

        BlueprintManifest m = bp.manifest();
        BlueprintManifest newManifest = new BlueprintManifest(m.formatVersion(), m.id(), m.name(), m.author(),
                m.primaryWeaponType(), m.forms(), slotTemplates, m.requiredSlots(), paths, m.iconPng(), m.partTemplates(), m.stowed());
        Blueprint out = new Blueprint(newManifest, entries, meshes, bp.animations());
        PartMeshData storedMesh = partMesh(out, partId).orElse(null);
        if (storedMesh != null) {
            int computed = computeBudgetMb(storedMesh, 1f, 1f, 1f);
            out = replacePart(out, part.withBudgetMb(computed));
        }
        return Optional.of(out);
    }

    // ------------------------------------------------------------------ 玩家自定义部件模板与模板复制（docs/54-C）

    /** 单次模板复制允许的最大数量。 */
    public static final int MAX_TEMPLATE_COPIES = 16;

    /** 源部件 id 对应的模板键：安全化并加 pt_ 前缀，最长 64 字符。 */
    public static String templateIdFor(String partId) {
        String clean = partId == null ? "" : partId.replaceAll("[^A-Za-z0-9_-]", "_");
        if (clean.isEmpty()) {
            clean = "part";
        }
        if (clean.length() > 61) {
            clean = clean.substring(0, 61);
        }
        return "pt_" + clean;
    }

    /**
     * 把指定部件存为蓝图内自定义模板：快照几何网格 JSON、槽位、部件模板、变换、端口、材料填充与颜色配置。
     * runtimeFills 非空时优先使用（锻造台当前材料设定），否则沿用蓝图声明的 fills；同模板键重复保存会覆盖旧快照。
     */
    public static Optional<Blueprint> savePartTemplate(Blueprint bp, String partId, List<BlueprintFill> runtimeFills) {
        BlueprintPart p = bp == null ? null : bp.partById(partId).orElse(null);
        if (p == null) {
            return Optional.empty();
        }
        JsonObject meshJson = bp.meshes().get(p.mesh());
        if (meshJson == null) {
            return Optional.empty();
        }
        String tid = templateIdFor(partId);
        List<BlueprintFill> fills = runtimeFills != null && !runtimeFills.isEmpty()
                ? List.copyOf(runtimeFills) : p.fills();
        String name = p.id().length() > 32 ? p.id().substring(0, 32) : p.id();
        PartTemplateRef tpl = new PartTemplateRef(tid, name, p.slot(), p.template(), meshJson.toString(),
                p.budgetMb(), p.allowFloating(), fills, p.transform(), p.ports(), p.config(), p.parent());
        List<PartTemplateRef> out = new ArrayList<>();
        boolean replaced = false;
        for (PartTemplateRef t : bp.manifest().partTemplates()) {
            if (t.templateId().equals(tid)) {
                out.add(tpl);
                replaced = true;
            } else {
                out.add(t);
            }
        }
        if (!replaced) {
            out.add(tpl);
        }
        return Optional.of(withPartTemplates(bp, out));
    }

    /** 写入蓝图作者署名（空或相同则原样返回；去除控制字符并限 32 字符）。 */
    public static Optional<Blueprint> withAuthor(Blueprint bp, String author) {
        if (bp == null) {
            return Optional.empty();
        }
        String clean = author == null ? "" : author.replaceAll("[\\p{Cntrl}]", "").trim();
        if (clean.length() > 32) {
            clean = clean.substring(0, 32);
        }
        if (clean.isEmpty()) {
            return Optional.of(bp);
        }
        BlueprintManifest m = bp.manifest();
        if (clean.equals(m.author())) {
            return Optional.of(bp);
        }
        BlueprintManifest nm = new BlueprintManifest(m.formatVersion(), m.id(), m.name(), clean,
                m.primaryWeaponType(), m.forms(), m.slotTemplates(), m.requiredSlots(), m.parts(), m.iconPng(),
                m.partTemplates(), m.stowed());
        return Optional.of(new Blueprint(nm, bp.parts(), bp.meshes(), bp.animations()));
    }

    /** 把指定部件存为模板（沿用蓝图声明的 fills）。 */
    public static Optional<Blueprint> savePartTemplate(Blueprint bp, String partId) {
        return savePartTemplate(bp, partId, null);
    }

    /** 删除蓝图内自定义模板。 */
    public static Optional<Blueprint> removePartTemplate(Blueprint bp, String templateId) {
        if (bp == null || templateId == null) {
            return Optional.empty();
        }
        List<PartTemplateRef> out = new ArrayList<>();
        boolean found = false;
        for (PartTemplateRef t : bp.manifest().partTemplates()) {
            if (t.templateId().equals(templateId)) {
                found = true;
            } else {
                out.add(t);
            }
        }
        return found ? Optional.of(withPartTemplates(bp, out)) : Optional.empty();
    }

    /** 替换 manifest.partTemplates（其余字段保持不变）。 */
    private static Blueprint withPartTemplates(Blueprint bp, List<PartTemplateRef> templates) {
        BlueprintManifest m = bp.manifest();
        BlueprintManifest nm = new BlueprintManifest(m.formatVersion(), m.id(), m.name(), m.author(),
                m.primaryWeaponType(), m.forms(), m.slotTemplates(), m.requiredSlots(), m.parts(), m.iconPng(),
                List.copyOf(templates));
        return new Blueprint(nm, bp.parts(), bp.meshes(), bp.animations());
    }

    /**
     * 按模板复制 count 个新部件实例：几何与材料填充同模板，新部件拥有独立 mesh 文件（可单独编辑），
     * links 为空（不自动连线），打磨/铭文/宝石由 {@link #toPartStates} 初始化为空。
     * 核心槽位已占用时拒绝；核心槽未占用时最多复制 1 个。数量受 {@link #MAX_TEMPLATE_COPIES} 与剩余部件上限约束。
     */
    public static Optional<Blueprint> copyPartTemplate(Blueprint bp, String templateId, int count) {
        if (bp == null || templateId == null || count <= 0) {
            return Optional.empty();
        }
        PartTemplateRef tpl = null;
        for (PartTemplateRef t : bp.manifest().partTemplates()) {
            if (t.templateId().equals(templateId)) {
                tpl = t;
                break;
            }
        }
        if (tpl == null || tpl.template() == null || !isValidSlot(tpl.slot())) {
            return Optional.empty();
        }
        // docs/67：非刃鞘武器类型不允许复制刀鞘模板
        if (!com.morrow.glorymod.material.SheathRules.templateAllowedForType(bp.manifest().primaryWeaponType(), tpl.slot())) {
            return Optional.empty();
        }
        int room = MAX_PARTS - bp.parts().size();
        int n = Math.min(Math.min(count, MAX_TEMPLATE_COPIES), room);
        if (n <= 0) {
            return Optional.empty();
        }
        WeaponTypeDef type = GloryData.weaponType(bp.manifest().primaryWeaponType());
        boolean coreSlot = type != null && type.effectiveCoreSlots().contains(tpl.slot());
        if (coreSlot) {
            if (isCoreSlotConflict(bp, null, tpl.slot())) {
                return Optional.empty();
            }
            n = 1;
        }
        PartMeshData meshData;
        try {
            JsonElement parsed = JsonParser.parseString(tpl.meshJson());
            if (!parsed.isJsonObject()) {
                return Optional.empty();
            }
            meshData = MeshJson.fromJson(parsed.getAsJsonObject()).orElse(null);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        if (meshData == null) {
            return Optional.empty();
        }
        String base = tpl.templateId().startsWith("pt_") ? tpl.templateId().substring(3) : tpl.templateId();
        base = base.replaceAll("[^A-Za-z0-9_-]", "_");
        if (base.isEmpty()) {
            base = "part";
        }
        if (base.length() > 48) {
            base = base.substring(0, 48);
        }

        List<BlueprintPart> parts = new ArrayList<>();
        Set<String> usedIds = new HashSet<>();
        for (PartEntry e : bp.parts()) {
            parts.add(e.part());
            usedIds.add(e.part().id());
        }
        Map<String, JsonObject> meshes = new LinkedHashMap<>(bp.meshes());
        Map<String, ResourceLocation> slotTemplates = new LinkedHashMap<>(bp.manifest().slotTemplates());
        slotTemplates.putIfAbsent(tpl.slot(), tpl.template());
        List<String> paths = new ArrayList<>(bp.manifest().parts());
        Optional<String> parent = tpl.parent().filter(id -> bp.partById(id).isPresent());
        int filled = 0;
        for (BlueprintFill f : tpl.fills()) {
            filled += Math.max(0, f.volumeMb());
        }
        float sx = tpl.transform().scale().x(), sy = tpl.transform().scale().y(), sz = tpl.transform().scale().z();
        int geoBudget = computeBudgetMb(meshData, sx, sy, sz);
        int budget = Math.max(1, Math.min(MAX_BUDGET_MB, Math.max(Math.max(tpl.budgetMb(), geoBudget), filled)));
        for (int i = 0; i < n; i++) {
            String newId = uniqueCopyId(usedIds, base);
            usedIds.add(newId);
            String meshPath = "meshes/" + newId + ".json";
            meshes.put(meshPath, MeshJson.toJson(newId, meshData));
            BlueprintPart copy = new BlueprintPart(newId, tpl.slot(), tpl.template(), meshPath, budget,
                    tpl.allowFloating(), tpl.fills(), tpl.transform(), tpl.ports(), List.of(), parent, tpl.config());
            parts.add(copy);
            paths.add("parts/" + newId + ".json");
        }
        BlueprintManifest m = bp.manifest();
        BlueprintManifest nm = new BlueprintManifest(m.formatVersion(), m.id(), m.name(), m.author(),
                m.primaryWeaponType(), m.forms(), slotTemplates, m.requiredSlots(), List.copyOf(paths),
                m.iconPng(), m.partTemplates(), m.stowed());
        List<PartEntry> entries = new ArrayList<>(parts.size());
        for (BlueprintPart p : parts) {
            entries.add(new PartEntry("parts/" + p.id() + ".json", p));
        }
        return Optional.of(new Blueprint(nm, List.copyOf(entries), meshes, bp.animations()));
    }

    private static String uniqueCopyId(Set<String> used, String base) {
        String candidate = base.length() > 56 ? base.substring(0, 56) : base;
        String first = candidate + "_copy";
        if (isValidPartId(first) && !used.contains(first)) {
            return first;
        }
        for (int k = 2; k < 1000; k++) {
            String id = candidate + "_copy" + k;
            if (isValidPartId(id) && !used.contains(id)) {
                return id;
            }
        }
        return candidate + "_c";
    }

    /** 删除部件：子部件提升到被删部件的父级；清理所有指向它的链接与未共享 mesh 文件。 */
    public static Optional<Blueprint> removePart(Blueprint bp, String partId) {
        if (bp == null || bp.partById(partId).isEmpty()) {
            return Optional.empty();
        }
        BlueprintPart removed = bp.partById(partId).orElseThrow();
        List<BlueprintPart> remaining = new ArrayList<>();
        for (PartEntry e : bp.parts()) {
            BlueprintPart p = e.part();
            if (p.id().equals(partId)) {
                continue;
            }
            if (p.parent().isPresent() && p.parent().get().equals(partId)) {
                p = p.withParent(removed.parent());
            }
            List<BlueprintLink> links = new ArrayList<>();
            for (BlueprintLink l : p.links()) {
                if (!l.to().equals(partId)) {
                    links.add(l);
                }
            }
            remaining.add(p.withLinks(links));
        }
        Set<String> usedMeshes = new HashSet<>();
        for (BlueprintPart p : remaining) {
            usedMeshes.add(p.mesh());
        }
        Map<String, JsonObject> meshes = new LinkedHashMap<>(bp.meshes());
        if (!usedMeshes.contains(removed.mesh())) {
            meshes.remove(removed.mesh());
        }
        return Optional.of(rebuildEntries(bp.manifest(), remaining, meshes, bp.animations(), removed.mesh() != null));
    }

    /** 重命名部件：同步 manifest.parts、部件 path、其他部件的 links.to、子部件 parent、动画轨道 part。 */
    public static Optional<Blueprint> renamePart(Blueprint bp, String oldId, String newId) {
        if (bp == null || !isValidPartId(newId) || bp.partById(oldId).isEmpty()) {
            return Optional.empty();
        }
        if (!oldId.equals(newId) && bp.partById(newId).isPresent()) {
            return Optional.empty();
        }
        List<BlueprintPart> parts = new ArrayList<>();
        for (PartEntry e : bp.parts()) {
            BlueprintPart p = e.part();
            if (p.id().equals(oldId)) {
                p = p.withId(newId);
            } else {
                List<BlueprintLink> links = new ArrayList<>();
                for (BlueprintLink l : p.links()) {
                    links.add(l.to().equals(oldId) ? new BlueprintLink(l.port(), newId, l.toPort()) : l);
                }
                Optional<String> parent = p.parent().filter(oldId::equals).isPresent()
                        ? Optional.of(newId) : p.parent();
                p = p.withLinks(links).withParent(parent);
            }
            parts.add(p);
        }
        Map<String, JsonObject> anims = new LinkedHashMap<>();
        for (Map.Entry<String, JsonObject> e : bp.animations().entrySet()) {
            JsonObject copy = e.getValue().deepCopy();
            JsonElement tracksEl = copy.get("tracks");
            if (tracksEl != null && tracksEl.isJsonArray()) {
                for (JsonElement te : tracksEl.getAsJsonArray()) {
                    if (te.isJsonObject()) {
                        JsonObject to = te.getAsJsonObject();
                        JsonElement pe = to.get("part");
                        if (pe != null && pe.isJsonPrimitive() && oldId.equals(pe.getAsString())) {
                            to.addProperty("part", newId);
                        }
                    }
                }
            }
            anims.put(e.getKey(), copy);
        }
        Blueprint result = rebuildEntries(bp.manifest(), parts, bp.meshes(), anims, false);
        // rebuildEntries 默认 parts/<id>.json，天然更新 manifest.parts 与 PartEntry.path
        return Optional.of(result);
    }

    /** 设置父文件夹（防止环与自引用；null/empty 表示根级）。 */
    public static Optional<Blueprint> setParent(Blueprint bp, String partId, Optional<String> newParentId) {
        if (bp == null || bp.partById(partId).isEmpty()) {
            return Optional.empty();
        }
        if (newParentId.isPresent()) {
            String pid = newParentId.get();
            if (pid.equals(partId) || bp.partById(pid).isEmpty()) {
                return Optional.empty();
            }
            // 环检测：沿 newParent 向上找祖先，若遇到 partId 则成环
            String cur = pid;
            Set<String> seen = new HashSet<>();
            while (cur != null && seen.add(cur)) {
                if (cur.equals(partId)) {
                    return Optional.empty();
                }
                Optional<String> next = bp.partById(cur).flatMap(BlueprintPart::parent);
                cur = next.orElse(null);
            }
        }
        List<BlueprintPart> parts = new ArrayList<>();
        for (PartEntry e : bp.parts()) {
            BlueprintPart p = e.part();
            parts.add(p.id().equals(partId) ? p.withParent(newParentId) : p);
        }
        return Optional.of(replacePartsKeepPaths(bp, parts));
    }

    public static Optional<Blueprint> withPartBudget(Blueprint bp, String partId, int budgetMb) {
        BlueprintPart p = bp.partById(partId).orElse(null);
        if (p == null || budgetMb <= 0 || budgetMb > MAX_BUDGET_MB || budgetMb < p.filledMb()) {
            return Optional.empty();
        }
        // 预算由几何体积自动计算：拒绝把预算压到几何体积以下（否则可用极少材料换取完整模型属性/攻击距离）
        PartMeshData mesh = partMesh(bp, partId).orElse(null);
        if (mesh != null) {
            float sx = p.transform().scale().x(), sy = p.transform().scale().y(), sz = p.transform().scale().z();
            if (Float.isFinite(sx) && Float.isFinite(sy) && Float.isFinite(sz) && sx > 0 && sy > 0 && sz > 0) {
                int minimum = p.allowFloating()
                        ? computeMaxBudgetMb(bp, partId, mesh, sx, sy, sz)
                        : computeBudgetMb(mesh, sx, sy, sz);
                if (budgetMb < minimum) {
                    return Optional.empty();
                }
            }
        }
        return Optional.of(replacePart(bp, p.withBudgetMb(budgetMb)));
    }

    public static Optional<Blueprint> withPartAllowFloating(Blueprint bp, String partId, boolean value) {
        BlueprintPart p = bp.partById(partId).orElse(null);
        if (p == null) {
            return Optional.empty();
        }
        BlueprintPart updated = p.withAllowFloating(value);
        PartMeshData mesh = partMesh(bp, partId).orElse(null);
        if (mesh != null) {
            float sx = p.transform().scale().x(), sy = p.transform().scale().y(), sz = p.transform().scale().z();
            int base = computeBudgetMb(mesh, sx, sy, sz);
            int budget = value ? computeMaxBudgetMb(bp, partId, mesh, sx, sy, sz) : base;
            if (!value) {
                budget = Math.max(budget, p.filledMb());
            }
            updated = updated.withBudgetMb(budget);
        }
        return Optional.of(replacePart(bp, updated));
    }

    public static Optional<Blueprint> withPartConfig(Blueprint bp, String partId, com.morrow.glorymod.part.PartConfig config) {
        BlueprintPart p = bp.partById(partId).orElse(null);
        if (p == null || config == null) {
            return Optional.empty();
        }
        return Optional.of(replacePart(bp, p.withConfig(config)));
    }

    public static Optional<Blueprint> withPartSlot(Blueprint bp, String partId, String slot) {
        BlueprintPart p = bp.partById(partId).orElse(null);
        if (p == null || !isValidSlot(slot) || isCoreSlotConflict(bp, partId, slot)) {
            return Optional.empty();
        }
        Blueprint out = replacePart(bp, p.withSlot(slot));
        BlueprintManifest m = out.manifest();
        Map<String, ResourceLocation> st = new LinkedHashMap<>(m.slotTemplates());
        st.putIfAbsent(slot, p.template());
        BlueprintManifest nm = new BlueprintManifest(m.formatVersion(), m.id(), m.name(), m.author(),
                m.primaryWeaponType(), m.forms(), st, m.requiredSlots(), m.parts(), m.iconPng(), m.partTemplates(), m.stowed());
        return Optional.of(new Blueprint(nm, out.parts(), out.meshes(), out.animations()));
    }

    /**
     * 切换部件模板（仅蓝图绘制台允许）：更新部件 template，并按模板声明的 slot 同步部件槽位，
     * 同时把 manifest.slotTemplates 的对应槽位更新为新模板。保留原有预算、网格与材料计划（由规则校验决定是否合法）。
     */
    public static Optional<Blueprint> withPartTemplate(Blueprint bp, String partId, ResourceLocation templateId) {
        BlueprintPart p = bp.partById(partId).orElse(null);
        if (p == null || templateId == null) {
            return Optional.empty();
        }
        PartTemplateDef tpl = GloryData.partTemplate(templateId);
        if (tpl == null) {
            return Optional.empty();
        }
        String newSlot = isValidSlot(tpl.slot()) ? tpl.slot() : p.slot();
        if (isCoreSlotConflict(bp, partId, newSlot)) {
            return Optional.empty();
        }
        BlueprintPart updated = p.withTemplate(templateId).withSlot(newSlot);
        Blueprint out = replacePart(bp, updated);
        BlueprintManifest m = out.manifest();
        Map<String, ResourceLocation> st = new LinkedHashMap<>(m.slotTemplates());
        st.put(newSlot, templateId);
        BlueprintManifest nm = new BlueprintManifest(m.formatVersion(), m.id(), m.name(), m.author(),
                m.primaryWeaponType(), m.forms(), st, m.requiredSlots(), m.parts(), m.iconPng(), m.partTemplates(), m.stowed());
        return Optional.of(new Blueprint(nm, out.parts(), out.meshes(), out.animations()));
    }

    /**
     * 核心槽位是否已被其它部件占用（每个核心槽位只允许一个部件）：slot 属于当前武器类型的核心槽位
     * （主核心槽位或 grip），且蓝图中已存在另一个使用该槽位的部件时返回 true。
     * ignorePartId 为非空时忽略该部件自身（改槽位/改模板）。
     */
    public static boolean isCoreSlotConflict(Blueprint bp, String ignorePartId, String slot) {
        if (bp == null || slot == null || slot.isBlank()) {
            return false;
        }
        WeaponTypeDef wt = GloryData.weaponType(bp.manifest().primaryWeaponType());
        if (wt == null || !wt.effectiveCoreSlots().contains(slot)) {
            return false;
        }
        for (PartEntry e : bp.parts()) {
            BlueprintPart p = e.part();
            if (slot.equals(p.slot()) && (ignorePartId == null || !ignorePartId.equals(p.id()))) {
                return true;
            }
        }
        return false;
    }

    public static Optional<Blueprint> withPartTransform(Blueprint bp, String partId, TransformData t) {
        BlueprintPart p = bp.partById(partId).orElse(null);
        if (p == null || !TransformData.isValid(t)) {
            return Optional.empty();
        }
        BlueprintPart updated = p.withTransform(toBlueprintTransform(t));
        float oldSx = p.transform().scale().x(), oldSy = p.transform().scale().y(), oldSz = p.transform().scale().z();
        boolean scaleChanged = Math.abs(t.sx() - oldSx) > 1e-5f || Math.abs(t.sy() - oldSy) > 1e-5f || Math.abs(t.sz() - oldSz) > 1e-5f;
        if (scaleChanged) {
            PartMeshData mesh = partMesh(bp, partId).orElse(null);
            int budget = p.allowFloating()
                    ? computeMaxBudgetMb(bp, partId, mesh, t.sx(), t.sy(), t.sz())
                    : computeBudgetMb(mesh, t.sx(), t.sy(), t.sz());
            updated = updated.withBudgetMb(Math.max(budget, p.filledMb()));
        }
        return Optional.of(replacePart(bp, updated));
    }

    /** 用新的网格数据替换部件的 mesh JSON（同步 meshId 命名），保留 partId/transform/fills；预算按新网格体积自动重算。 */
    public static Optional<Blueprint> withPartMesh(Blueprint bp, String partId, PartMeshData data) {
        BlueprintPart p = bp.partById(partId).orElse(null);
        if (p == null || !MeshJson.isValid(data)) {
            return Optional.empty();
        }
        String meshKey = meshKeyFromPath(p.mesh(), partId);
        Map<String, JsonObject> meshes = new LinkedHashMap<>(bp.meshes());
        meshes.put(p.mesh(), MeshJson.toJson(meshKey, data));
        float sx = p.transform().scale().x(), sy = p.transform().scale().y(), sz = p.transform().scale().z();
        int budget = p.allowFloating() ? computeMaxBudgetMb(bp, partId, data, sx, sy, sz) : computeBudgetMb(data, sx, sy, sz);
        BlueprintPart updated = p.withBudgetMb(Math.max(budget, p.filledMb()));
        return Optional.of(new Blueprint(bp.manifest(), replacePart(bp, updated).parts(), meshes, bp.animations()));
    }

    /**
     * 由网格几何体积与 transform 缩放直接计算部件体积预算（mb），四舍五入取整数并夹在 [1, MAX_BUDGET_MB]。
     * mesh 为 null 或无效时回退 1mb。
     */
    public static int computeBudgetMb(PartMeshData mesh, float sx, float sy, float sz) {
        if (mesh == null || !Float.isFinite(sx) || !Float.isFinite(sy) || !Float.isFinite(sz)) {
            return 1;
        }
        return computeBudgetMbFromFactor(mesh, Math.abs((double) sx * sy * sz));
    }

    private static int computeBudgetMbFromFactor(PartMeshData mesh, double scaleFactor) {
        if (mesh == null || !Double.isFinite(scaleFactor) || scaleFactor <= 0.0) {
            return 1;
        }
        long mb = Math.round(MeshOps.volume(mesh) * scaleFactor * MB_PER_M3);
        return (int) Math.max(1L, Math.min((long) MAX_BUDGET_MB, mb));
    }

    /**
     * 魔法部件按动画最大体积计算体积预算：在所有形态切换动画的关键帧（含基础姿态兜底）中取
     * max(|sx*sy*sz|)，与网格体积相乘；非魔法部件与无动画时等同 {@link #computeBudgetMb}。
     */
    public static int computeMaxBudgetMb(Blueprint bp, String partId, PartMeshData mesh, float sx, float sy, float sz) {
        int base = computeBudgetMb(mesh, sx, sy, sz);
        BlueprintPart p = bp != null ? bp.partById(partId).orElse(null) : null;
        if (p == null || !p.allowFloating() || mesh == null) {
            return base;
        }
        double maxFactor = Math.abs((double) sx * sy * sz);
        for (BlueprintFormRef form : bp.manifest().forms()) {
            JsonObject anim = form.switchAnimation().map(bp.animations()::get).orElse(null);
            if (anim != null) {
                maxFactor = Math.max(maxFactor, FormAnimSupport.maxScaleVolumeFactor(anim, partId, sx, sy, sz));
            }
        }
        return Math.max(base, computeBudgetMbFromFactor(mesh, maxFactor));
    }

    /**
     * 同步所有魔法部件的体积预算为动画最大体积；非魔法部件保持不变。
     * 若旧填充体积大于新计算值则保底为已填体积，避免产生非法蓝图。
     */
    public static Blueprint syncMagicBudgets(Blueprint bp) {
        if (bp == null || bp.parts().isEmpty()) {
            return bp;
        }
        List<PartEntry> entries = new ArrayList<>();
        boolean changed = false;
        for (PartEntry entry : bp.parts()) {
            BlueprintPart p = entry.part();
            if (!p.allowFloating()) {
                entries.add(entry);
                continue;
            }
            PartMeshData mesh = partMesh(bp, p.id()).orElse(null);
            if (mesh == null) {
                entries.add(entry);
                continue;
            }
            int budget = computeMaxBudgetMb(bp, p.id(), mesh,
                    p.transform().scale().x(), p.transform().scale().y(), p.transform().scale().z());
            budget = Math.max(budget, p.filledMb());
            if (budget != p.budgetMb()) {
                p = p.withBudgetMb(budget);
                changed = true;
            }
            entries.add(new PartEntry(entry.path(), p));
        }
        return changed ? new Blueprint(bp.manifest(), entries, bp.meshes(), bp.animations()) : bp;
    }

    public static Optional<PartMeshData> partMesh(Blueprint bp, String partId) {
        BlueprintPart p = bp.partById(partId).orElse(null);
        if (p == null) {
            return Optional.empty();
        }
        JsonObject raw = bp.meshes().get(p.mesh());
        if (raw != null) {
            Optional<PartMeshData> m = MeshJson.fromJson(raw);
            if (m.isPresent()) {
                return m;
            }
        }
        return Optional.empty();
    }

    /** 必需槽位开关。 */
    public static Blueprint withRequiredSlot(Blueprint bp, String slot, boolean required) {
        List<String> req = new ArrayList<>(bp.manifest().requiredSlots());
        if (required && !req.contains(slot)) {
            req.add(slot);
        } else if (!required) {
            req.remove(slot);
        }
        BlueprintManifest m = bp.manifest();
        BlueprintManifest nm = new BlueprintManifest(m.formatVersion(), m.id(), m.name(), m.author(),
                m.primaryWeaponType(), m.forms(), m.slotTemplates(), List.copyOf(req), m.parts(), m.iconPng(), m.partTemplates(), m.stowed());
        return new Blueprint(nm, bp.parts(), bp.meshes(), bp.animations());
    }

    // ------------------------------------------------------------------ 端口链接

    public static Optional<Blueprint> linkParts(Blueprint bp, String fromPartId, String fromPort,
                                                String toPartId, String toPort) {
        BlueprintPart from = bp.partById(fromPartId).orElse(null);
        BlueprintPart to = bp.partById(toPartId).orElse(null);
        if (from == null || to == null || fromPartId.equals(toPartId)
                || !isPortId(fromPort) || !isPortId(toPort)) {
            return Optional.empty();
        }
        BlueprintLink link = new BlueprintLink(fromPort, toPartId, toPort);
        List<BlueprintLink> links = appendLinkIfAbsent(from.links(), link);
        List<BlueprintPort> fromPorts = ensurePortList(from.ports(), fromPort, from);
        List<BlueprintPort> toPorts = ensurePortList(to.ports(), toPort, to);
        BlueprintPart newFrom = from.withLinks(links).withPorts(fromPorts);
        BlueprintPart newTo = to.withPorts(toPorts);
        List<BlueprintPart> updated = new ArrayList<>(bp.parts().size());
        for (PartEntry e : bp.parts()) {
            if (e.part().id().equals(fromPartId)) {
                updated.add(newFrom);
            } else if (e.part().id().equals(toPartId)) {
                updated.add(newTo);
            } else {
                updated.add(e.part());
            }
        }
        return Optional.of(replacePartsKeepPaths(bp, updated));
    }

    /** 清空某部件的所有连接（用于手动断开/重连）。 */
    public static Optional<Blueprint> clearLinks(Blueprint bp, String partId) {
        BlueprintPart p = bp.partById(partId).orElse(null);
        if (p == null) {
            return Optional.empty();
        }
        return Optional.of(replacePart(bp, p.withLinks(List.of())));
    }

    // ------------------------------------------------------------------ 形态

    /** 添加形态：写入 manifest.forms 并生成带 commit_form 标记的默认切换动画文件。 */
    public static Optional<Blueprint> addForm(Blueprint bp, ResourceLocation formId, ResourceLocation weaponType) {
        if (bp == null || formId == null || weaponType == null) {
            return Optional.empty();
        }
        for (BlueprintFormRef f : bp.manifest().forms()) {
            if (f.formId().equals(formId)) {
                return Optional.empty();
            }
        }
        String baseName = formId.getPath().replaceAll("[^A-Za-z0-9_-]", "_");
        String animPath = uniqueAnimPath(bp.animations(), "animations/switch_" + baseName + ".json");
        int dur = 14;
        JsonObject anim = new JsonObject();
        anim.addProperty("formatVersion", 1);
        anim.addProperty("id", animPath.substring("animations/".length(), animPath.length() - 5));
        anim.addProperty("durationTicks", dur);
        // 初始轨道：每部件从当前蓝图基础姿态出发（无关键帧时也绝不套用 35 度演示倾斜兜底）
        JsonArray tracks = new JsonArray();
        for (PartEntry entry : bp.parts()) {
            BlueprintTransform bt = entry.part().transform();
            com.morrow.glorymod.part.TransformData tf = fromBlueprintTransform(bt);
            JsonObject track = new JsonObject();
            track.addProperty("part", entry.part().id());
            JsonArray keys = new JsonArray();
            keys.add(com.morrow.glorymod.form.FormAnimSupport.keyObject(0, tf));
            keys.add(com.morrow.glorymod.form.FormAnimSupport.keyObject(dur, tf));
            track.add("keys", keys);
            tracks.add(track);
        }
        anim.add("tracks", tracks);
        JsonArray markers = new JsonArray();
        JsonObject marker = new JsonObject();
        marker.addProperty("tick", dur / 2);
        marker.addProperty("type", "commit_form");
        marker.addProperty("formId", formId.toString());
        markers.add(marker);
        anim.add("markers", markers);

        Map<String, JsonObject> animations = new LinkedHashMap<>(bp.animations());
        animations.put(animPath, anim);
        List<BlueprintFormRef> forms = new ArrayList<>(bp.manifest().forms());
        forms.add(new BlueprintFormRef(formId, weaponType, Optional.of(animPath)));
        BlueprintManifest m = bp.manifest();
        BlueprintManifest nm = new BlueprintManifest(m.formatVersion(), m.id(), m.name(), m.author(),
                m.primaryWeaponType(), List.copyOf(forms), m.slotTemplates(), m.requiredSlots(), m.parts(), m.iconPng(), m.partTemplates(), m.stowed());
        return Optional.of(new Blueprint(nm, bp.parts(), bp.meshes(), animations));
    }

    /** docs/60 M5：设置/清除某形态的双持配置（dual=null 清除）；非法分组返回 empty。 */
    public static Optional<Blueprint> withFormDual(Blueprint bp, ResourceLocation formId,
                                                   com.morrow.glorymod.weapon.DualWield dual) {
        if (bp == null || formId == null) {
            return Optional.empty();
        }
        if (dual != null) {
            List<String> allIds = new ArrayList<>();
            for (PartEntry e : bp.parts()) {
                allIds.add(e.part().id());
            }
            if (dual.validate(allIds) != null) {
                return Optional.empty();
            }
        }
        List<BlueprintFormRef> forms = new ArrayList<>();
        boolean found = false;
        for (BlueprintFormRef f : bp.manifest().forms()) {
            if (f.formId().equals(formId)) {
                found = true;
                forms.add(new BlueprintFormRef(f.formId(), f.weaponType(), f.switchAnimation(),
                        Optional.ofNullable(dual)));
            } else {
                forms.add(f);
            }
        }
        if (!found) {
            return Optional.empty();
        }
        BlueprintManifest m = bp.manifest();
        BlueprintManifest nm = new BlueprintManifest(m.formatVersion(), m.id(), m.name(), m.author(),
                m.primaryWeaponType(), List.copyOf(forms), m.slotTemplates(), m.requiredSlots(), m.parts(),
                m.iconPng(), m.partTemplates(), m.stowed());
        return Optional.of(new Blueprint(nm, bp.parts(), bp.meshes(), bp.animations()));
    }

    public static Optional<Blueprint> removeForm(Blueprint bp, ResourceLocation formId) {
        List<BlueprintFormRef> existing = bp == null ? List.of() : bp.manifest().forms();
        if (existing.size() <= 1) {
            return Optional.empty();
        }
        // 形态 0 是主形态（primaryWeaponType 对应形态），删除会导致 manifest 与 forms[0] 类型不一致，直接拒绝
        if (existing.get(0).formId().equals(formId)) {
            return Optional.empty();
        }
        List<BlueprintFormRef> forms = new ArrayList<>();
        Set<String> usedAnims = new HashSet<>();
        boolean found = false;
        for (BlueprintFormRef f : existing) {
            if (f.formId().equals(formId)) {
                found = true;
            } else {
                forms.add(f);
                f.switchAnimation().ifPresent(usedAnims::add);
            }
        }
        if (!found) {
            return Optional.empty();
        }
        Map<String, JsonObject> animations = new LinkedHashMap<>(bp.animations());
        animations.keySet().removeIf(k -> !usedAnims.contains(k));
        BlueprintManifest m = bp.manifest();
        BlueprintManifest nm = new BlueprintManifest(m.formatVersion(), m.id(), m.name(), m.author(),
                m.primaryWeaponType(), List.copyOf(forms), m.slotTemplates(), m.requiredSlots(), m.parts(), m.iconPng(), m.partTemplates(), m.stowed());
        return Optional.of(new Blueprint(nm, bp.parts(), bp.meshes(), animations));
    }

    /**
     * 切换主武器模板：同步重建必需槽位（仅保留新类型合法槽位 + 新类型核心槽位，剔除旧模板如 axe_head）、
     * 槽位模板表（仅保留新类型槽位）与基础形态武器类型，避免“剑模板却要求斧部件”。
     */
    public static Optional<Blueprint> setPrimaryWeaponType(Blueprint bp, ResourceLocation weaponType) {
        if (bp == null || weaponType == null) {
            return Optional.empty();
        }
        BlueprintManifest m = bp.manifest();
        ResourceLocation oldType = m.primaryWeaponType();
        WeaponTypeDef wt = GloryData.weaponType(weaponType);
        List<String> allowedSlots = new ArrayList<>(wt != null ? wt.effectiveSlots() : List.of());
        // docs/67：只有核心槽含 sheath 的武器类型（打刀）才拥有 sheath 槽位；类型未知时保留旧行为
        if (wt == null || wt.requiresSheath()) {
            if (!allowedSlots.contains(com.morrow.glorymod.material.SlotRoles.SHEATH_SLOT)) {
                allowedSlots.add(com.morrow.glorymod.material.SlotRoles.SHEATH_SLOT);
            }
        }
        Set<String> allowedSet = new HashSet<>(allowedSlots);

        // 必需槽位：以新模板核心槽位（含 grip）为主，仅额外保留旧必需里属于新模板合法槽位的项
        LinkedHashSet<String> req = new LinkedHashSet<>();
        if (wt != null) {
            req.addAll(wt.effectiveCoreSlots());
        }
        for (String s : m.requiredSlots()) {
            if (wt == null || allowedSet.contains(s)) {
                req.add(s);
            }
        }

        // 槽位模板：旧模板专属槽位（axe_head/handle 等）不再保留，新模板槽位按需补模板
        Map<String, ResourceLocation> slotTemplates = new LinkedHashMap<>();
        if (wt != null) {
            for (String slot : allowedSlots) {
                ResourceLocation tpl = m.slotTemplates().get(slot);
                if (tpl == null) {
                    tpl = findTemplateForSlot(slot);
                }
                if (tpl != null) {
                    slotTemplates.put(slot, tpl);
                }
            }
        } else {
            slotTemplates.putAll(m.slotTemplates());
        }

        // 基础形态：旧主类型对应的默认形态同步改为新武器类型
        List<BlueprintFormRef> forms = new ArrayList<>();
        for (BlueprintFormRef f : m.forms()) {
            if (f.formId().equals(oldType) && f.weaponType().equals(oldType)) {
                forms.add(new BlueprintFormRef(weaponType, weaponType, f.switchAnimation(), f.dual()));
            } else if (f.weaponType().equals(oldType) && f.switchAnimation().isEmpty()) {
                forms.add(new BlueprintFormRef(f.formId(), weaponType, f.switchAnimation(), f.dual()));
            } else {
                forms.add(f);
            }
        }
        if (forms.isEmpty()) {
            forms.add(new BlueprintFormRef(weaponType, weaponType, Optional.empty()));
        }
        BlueprintManifest nm = new BlueprintManifest(m.formatVersion(), m.id(), m.name(), m.author(),
                weaponType, List.copyOf(forms), slotTemplates, List.copyOf(req), m.parts(), m.iconPng(), m.partTemplates(), m.stowed());
        return Optional.of(new Blueprint(nm, bp.parts(), bp.meshes(), bp.animations()));
    }

    public static Optional<Blueprint> renameBlueprint(Blueprint bp, String name) {
        if (bp == null || name == null || name.isBlank() || name.length() > 64) {
            return Optional.empty();
        }
        BlueprintManifest m = bp.manifest();
        BlueprintManifest nm = new BlueprintManifest(m.formatVersion(), m.id(), name.trim(), m.author(),
                m.primaryWeaponType(), m.forms(), m.slotTemplates(), m.requiredSlots(), m.parts(), m.iconPng(), m.partTemplates(), m.stowed());
        return Optional.of(new Blueprint(nm, bp.parts(), bp.meshes(), bp.animations()));
    }

    /** 更新蓝图自定义 2D 物品图标（Base64 PNG，空串表示清除）。调用方负责校验图片格式/尺寸/大小。 */
    /** docs/60 M4：设置/清除蓝图入鞘展示（stowed = null 表示清除）。 */
    public static Optional<Blueprint> withStowed(Blueprint bp, BlueprintStowed stowed) {
        if (bp == null) {
            return Optional.empty();
        }
        BlueprintManifest m = bp.manifest();
        BlueprintManifest nm = new BlueprintManifest(m.formatVersion(), m.id(), m.name(), m.author(),
                m.primaryWeaponType(), m.forms(), m.slotTemplates(), m.requiredSlots(), m.parts(), m.iconPng(),
                m.partTemplates(), Optional.ofNullable(stowed));
        return Optional.of(new Blueprint(nm, bp.parts(), bp.meshes(), bp.animations()));
    }

    public static Optional<Blueprint> withIcon(Blueprint bp, String iconPng) {
        if (bp == null) {
            return Optional.empty();
        }
        BlueprintManifest m = bp.manifest();
        String clean = iconPng == null ? "" : iconPng;
        if (clean.equals(m.iconPng())) {
            return Optional.of(bp);
        }
        BlueprintManifest nm = new BlueprintManifest(m.formatVersion(), m.id(), m.name(), m.author(),
                m.primaryWeaponType(), m.forms(), m.slotTemplates(), m.requiredSlots(), m.parts(), clean,
                m.partTemplates(), m.stowed());
        return Optional.of(new Blueprint(nm, bp.parts(), bp.meshes(), bp.animations()));
    }

    // ------------------------------------------------------------------ 与 PartState 双向同步

    /**
     * 由蓝图结构生成运行时 {@link PartState} 列表；同 partId 的旧 PartState 保留其 fills 与 polish
     * （打磨不会因改 UV/几何而丢失），transform 以蓝图声明为准，meshSize 取网格实际包围盒。
     */
    public static List<PartState> toPartStates(Blueprint bp, List<PartState> previousParts) {
        Map<String, PartState> prevById = new HashMap<>();
        for (PartState p : previousParts) {
            prevById.put(p.partId(), p);
        }
        List<PartState> out = new ArrayList<>(bp.parts().size());
        for (PartEntry e : bp.parts()) {
            BlueprintPart p = e.part();
            PartState prev = prevById.get(p.id());
            List<MaterialFill> fills = prev != null ? prev.fills() : blueprintFillsToMaterialFills(p.fills());
            List<PartLink> links = new ArrayList<>(p.links().size());
            for (BlueprintLink l : p.links()) {
                links.add(new PartLink(l.port(), l.to(), l.toPort()));
            }
            float[] size = meshSize(bp, p);
            List<Float> meshSize = List.of(round4(size[0]), round4(size[1]), round4(size[2]));
            out.add(new PartState(p.id(), p.slot(), p.template(), p.mesh(), p.budgetMb(),
                    List.copyOf(fills), List.copyOf(links), fromBlueprintTransform(p.transform()),
                    p.allowFloating(), prev != null ? prev.polish() : null, meshSize,
                    prev != null ? prev.gems() : List.of(), p.config()));
        }
        return List.copyOf(out);
    }

    /** 把运行时 PartState 的 transform 与 fills 写回蓝图部件声明（导出/保存 .gfblueprint 前调用，保持声明与现场一致）。 */
    public static Blueprint syncBlueprintFromParts(Blueprint bp, List<PartState> parts) {
        Map<String, PartState> byId = new HashMap<>();
        for (PartState ps : parts) {
            byId.put(ps.partId(), ps);
        }
        List<PartEntry> out = new ArrayList<>(bp.parts().size());
        for (PartEntry e : bp.parts()) {
            BlueprintPart bpPart = e.part();
            PartState ps = byId.get(bpPart.id());
            if (ps == null) {
                out.add(e);
                continue;
            }
            List<BlueprintFill> fills = new ArrayList<>();
            for (MaterialFill f : ps.fills()) {
                fills.add(new BlueprintFill(f.materialId(), f.volumeMb(), Optional.ofNullable(f.group()), Optional.ofNullable(f.form())));
            }
            BlueprintPart next = bpPart.withTransform(toBlueprintTransform(ps.transform())).withFills(fills).withConfig(ps.config());
            out.add(new PartEntry(e.path(), next));
        }
        return new Blueprint(bp.manifest(), List.copyOf(out), bp.meshes(), bp.animations());
    }

    /** 导入蓝图到工作台时的初始 PartState：剥离蓝图声明 fills 与打磨（材料必须在游戏内从背包填充，杜绝白嫖材料）。 */
    public static List<PartState> freshPartStatesForImport(Blueprint bp) {
        List<PartState> out = new ArrayList<>(bp.parts().size());
        for (PartEntry e : bp.parts()) {
            BlueprintPart p = e.part();
            List<PartLink> links = new ArrayList<>(p.links().size());
            for (BlueprintLink l : p.links()) {
                links.add(new PartLink(l.port(), l.to(), l.toPort()));
            }
            float[] size = meshSize(bp, p);
            out.add(new PartState(p.id(), p.slot(), p.template(), p.mesh(), p.budgetMb(),
                    List.of(), List.copyOf(links), fromBlueprintTransform(p.transform()),
                    p.allowFloating(), null, List.of(round4(size[0]), round4(size[1]), round4(size[2])), List.of(), p.config()));
        }
        return List.copyOf(out);
    }

    public static BlueprintTransform toBlueprintTransform(TransformData t) {
        return new BlueprintTransform(new Vec3f(t.px(), t.py(), t.pz()),
                List.of(t.qx(), t.qy(), t.qz(), t.qw()), new Vec3f(t.sx(), t.sy(), t.sz()));
    }

    public static TransformData fromBlueprintTransform(BlueprintTransform t) {
        List<Float> r = t.rot();
        float qx = r.size() > 0 ? r.get(0) : 0f;
        float qy = r.size() > 1 ? r.get(1) : 0f;
        float qz = r.size() > 2 ? r.get(2) : 0f;
        float qw = r.size() > 3 ? r.get(3) : 1f;
        return new TransformData(t.pos().x(), t.pos().y(), t.pos().z(), qx, qy, qz, qw,
                t.scale().x(), t.scale().y(), t.scale().z());
    }

    // ------------------------------------------------------------------ 内部工具

    private static float[] meshSize(Blueprint bp, BlueprintPart p) {
        Optional<PartMeshData> m = partMesh(bp, p.id());
        if (m.isPresent()) {
            float[] s = m.get().size();
            if (s[0] > 0 && s[1] > 0 && s[2] > 0) {
                return s;
            }
        }
        PartTemplateDef tpl = GloryData.partTemplate(p.template());
        return cubeSizeOf(tpl);
    }

    private static List<MaterialFill> blueprintFillsToMaterialFills(List<BlueprintFill> fills) {
        List<MaterialFill> out = new ArrayList<>();
        for (BlueprintFill f : fills) {
            out.add(new MaterialFill(f.material(), f.volumeMb(), f.group().orElse(null), f.form().orElse(null)));
        }
        return out;
    }

    private static Blueprint replacePart(Blueprint bp, BlueprintPart replacement) {
        List<PartEntry> entries = new ArrayList<>(bp.parts().size());
        for (PartEntry e : bp.parts()) {
            if (e.part().id().equals(replacement.id())) {
                entries.add(new PartEntry("parts/" + replacement.id() + ".json", replacement));
            } else {
                entries.add(e);
            }
        }
        return new Blueprint(bp.manifest(), List.copyOf(entries), bp.meshes(), bp.animations());
    }

    private static Blueprint replacePartsKeepPaths(Blueprint bp, List<BlueprintPart> parts) {
        List<PartEntry> entries = new ArrayList<>(parts.size());
        for (BlueprintPart p : parts) {
            entries.add(new PartEntry("parts/" + p.id() + ".json", p));
        }
        return new Blueprint(bp.manifest(), List.copyOf(entries), bp.meshes(), bp.animations());
    }

    private static Blueprint rebuildEntries(BlueprintManifest m, List<BlueprintPart> parts,
                                            Map<String, JsonObject> meshes, Map<String, JsonObject> animations,
                                            boolean ignored) {
        List<PartEntry> entries = new ArrayList<>(parts.size());
        List<String> paths = new ArrayList<>(parts.size());
        for (BlueprintPart p : parts) {
            String path = "parts/" + p.id() + ".json";
            entries.add(new PartEntry(path, p));
            paths.add(path);
        }
        BlueprintManifest nm = new BlueprintManifest(m.formatVersion(), m.id(), m.name(), m.author(),
                m.primaryWeaponType(), m.forms(), m.slotTemplates(), m.requiredSlots(), List.copyOf(paths), m.iconPng(), m.partTemplates(), m.stowed());
        return new Blueprint(nm, List.copyOf(entries), meshes, animations);
    }

    private static List<PartEntry> toEntries(List<BlueprintPart> parts) {
        List<PartEntry> list = new ArrayList<>(parts.size());
        for (BlueprintPart p : parts) {
            list.add(new PartEntry("parts/" + p.id() + ".json", p));
        }
        return list;
    }

    private static TransformData placementBelow(BlueprintPart anchor, float[] childSize) {
        float[] anchorSize = sizeFromBlueprint(anchor);
        TransformData at = fromBlueprintTransform(anchor.transform());
        // 入门蓝图也按编辑器的贴合规则放置，避免剑刃与握柄间留下浮空间隙。
        float py = at.py() - (anchorSize[1] * Math.abs(at.sy()) + childSize[1]) * 0.5f + 0.002f;
        return new TransformData(at.px(), py, at.pz(), 0f, 0f, 0f, 1f, 1f, 1f, 1f);
    }

    private static TransformData placementBeside(BlueprintPart anchor, float[] childSize) {
        float[] anchorSize = sizeFromBlueprint(anchor);
        TransformData at = fromBlueprintTransform(anchor.transform());
        float px = at.px() + (anchorSize[0] * Math.abs(at.sx()) + childSize[0]) * 0.5f + 0.2f;
        return new TransformData(px, at.py(), at.pz(), 0f, 0f, 0f, 1f, 1f, 1f, 1f);
    }

    /** 计算部件当前网格在场景中的世界半尺寸（网格本地包围盒尺寸 × transform 缩放，取正数近似）。 */
    private static float[] worldPartDims(Blueprint bp, BlueprintPart part) {
        float[] size = null;
        var meshOpt = partMesh(bp, part.id());
        if (meshOpt.isPresent()) {
            float[] b = meshOpt.get().bounds();
            size = new float[]{b[3] - b[0], b[4] - b[1], b[5] - b[2]};
        }
        if (size == null || size[0] <= 1e-4f) size = cubeSizeOf(GloryData.partTemplate(part.template()));
        TransformData t = fromBlueprintTransform(part.transform());
        return new float[]{size[0] * Math.abs(t.sx()), size[1] * Math.abs(t.sy()), size[2] * Math.abs(t.sz())};
    }

    /** 新子部件紧贴父部件下方摆放（2mm 贴合，不产生物理浮空间隙也不过度重叠）。 */
    private static TransformData touchingBelow(Blueprint bp, BlueprintPart anchor, float[] childSize) {
        float[] a = worldPartDims(bp, anchor);
        TransformData at = fromBlueprintTransform(anchor.transform());
        float py = at.py() - (a[1] + childSize[1]) * 0.5f + 0.002f;
        return new TransformData(at.px(), py, at.pz(), 0f, 0f, 0f, 1f, 1f, 1f, 1f);
    }

    /** 新部件紧贴前一组件右侧 X 摆放（2mm 贴合，物理 AABB 接触）。 */
    private static TransformData touchingBeside(Blueprint bp, BlueprintPart anchor, float[] childSize) {
        float[] a = worldPartDims(bp, anchor);
        TransformData at = fromBlueprintTransform(anchor.transform());
        float px = at.px() + (a[0] + childSize[0]) * 0.5f - 0.002f;
        return new TransformData(px, at.py(), at.pz(), 0f, 0f, 0f, 1f, 1f, 1f, 1f);
    }

    private static float[] sizeFromBlueprint(BlueprintPart p) {
        PartTemplateDef tpl = GloryData.partTemplate(p.template());
        return cubeSizeOf(tpl);
    }

    private static float[] cubeSizeOf(PartTemplateDef tpl) {
        if (tpl != null && tpl.defaultCubeSize().size() == 3) {
            return sanitizeSize(new float[]{
                    tpl.defaultCubeSize().get(0), tpl.defaultCubeSize().get(1), tpl.defaultCubeSize().get(2)});
        }
        return new float[]{0.12f, 0.4f, 0.08f};
    }

    private static float[] sanitizeSize(float[] size) {
        return new float[]{
                clampDim(size[0]), clampDim(size[1]), clampDim(size[2])};
    }

    private static float clampDim(float v) {
        return Float.isFinite(v) ? Math.max(0.01f, Math.min(4f, v)) : 0.1f;
    }

    private static int firstBudget(PartTemplateDef tpl) {
        if (tpl != null && !tpl.budgetOptionsMb().isEmpty()) {
            int b = tpl.budgetOptionsMb().get(0);
            if (b > 0) {
                return b;
            }
        }
        return 1000;
    }

    public static List<BlueprintPort> defaultPorts(PartTemplateDef tpl, float[] size) {
        List<String> names = tpl != null && !tpl.ports().isEmpty() ? tpl.ports() : List.of("base", "tip");
        List<BlueprintPort> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String name : names) {
            if (name != null && seen.add(name)) {
                out.add(new BlueprintPort(name, portPos(name, size)));
            }
        }
        return out;
    }

    private static Vec3f portPos(String name, float[] size) {
        return switch (name) {
            case "base", "bottom" -> new Vec3f(0f, -size[1] * 0.5f, 0f);
            case "tip", "top" -> new Vec3f(0f, size[1] * 0.5f, 0f);
            default -> new Vec3f(0f, 0f, 0f);
        };
    }

    private static boolean isPortId(String s) {
        return s != null && s.length() >= 1 && s.length() <= 32;
    }

    private static String firstPortId(List<BlueprintPort> ports, String preferred) {
        for (BlueprintPort p : ports) {
            if (p.id().equals(preferred)) {
                return p.id();
            }
        }
        return ports.isEmpty() ? "base" : ports.get(0).id();
    }

    private static String findTargetPort(BlueprintPart target, String preferred) {
        return firstPortId(target.ports(), preferred);
    }

    private static BlueprintPart withLinkIfAbsent(BlueprintPart part, BlueprintLink link) {
        return part.withLinks(appendLinkIfAbsent(part.links(), link));
    }

    private static List<BlueprintLink> appendLinkIfAbsent(List<BlueprintLink> links, BlueprintLink link) {
        List<BlueprintLink> out = new ArrayList<>(links);
        for (BlueprintLink l : out) {
            if (l.port().equals(link.port()) && l.to().equals(link.to()) && l.toPort().equals(link.toPort())) {
                return out;
            }
        }
        out.add(link);
        return out;
    }


    private static List<BlueprintPort> ensurePortList(List<BlueprintPort> ports, String portId, BlueprintPart owner) {
        BlueprintPort found = null;
        for (BlueprintPort p : ports) {
            if (p.id().equals(portId)) {
                found = p;
            }
        }
        if (found != null) {
            return ports;
        }
        List<BlueprintPort> out = new ArrayList<>(ports);
        out.add(new BlueprintPort(portId, portPos(portId, sizeFromBlueprint(owner))));
        return out;
    }

    private static ResourceLocation defaultTemplateId() {
        return ResourceLocation.fromNamespaceAndPath("glory_forge", "standard_blade");
    }

    private static final int[] DEFAULT_PALETTE = {
            0xFF64B5F6, 0xFFFFB74D, 0xFF81C784, 0xFFE57373, 0xFFBA68C8,
            0xFF4DB6AC, 0xFFFFF176, 0xFFF06292, 0xFF90A4AE, 0xFFA1887F
    };

    /** 新部件默认纯色（循环调色板，用于蓝图阶段区分部件，不代表真实材料）。 */
    public static int defaultPaletteColor(int index) {
        return DEFAULT_PALETTE[Math.floorMod(index, DEFAULT_PALETTE.length)];
    }

    /** 某槽位可用的部件模板列表：优先 standard_&lt;slot&gt;，其余按 id 排序（护手/剑首/斧刃/斧柄等均有专属模板）。 */
    public static List<ResourceLocation> templatesForSlot(String slot) {
        List<ResourceLocation> out = new ArrayList<>();
        if (!isValidSlot(slot)) {
            return out;
        }
        ResourceLocation standard = ResourceLocation.fromNamespaceAndPath("glory_forge", "standard_" + slot);
        PartTemplateDef stdDef = GloryData.partTemplate(standard);
        if (stdDef != null && slot.equals(stdDef.slot())) {
            out.add(standard);
        }
        List<ResourceLocation> rest = new ArrayList<>();
        for (Map.Entry<ResourceLocation, PartTemplateDef> e : GloryData.partTemplates().entrySet()) {
            if (slot.equals(e.getValue().slot()) && !out.contains(e.getKey())) {
                rest.add(e.getKey());
            }
        }
        rest.sort(java.util.Comparator.comparing(ResourceLocation::toString));
        out.addAll(rest);
        return out;
    }

    public static ResourceLocation findTemplateForSlot(String slot) {
        List<ResourceLocation> candidates = templatesForSlot(slot);
        if (!candidates.isEmpty()) {
            return candidates.get(0);
        }
        return defaultTemplateId();
    }

    private static String sanitizePartId(String raw, int index) {
        if (raw == null) {
            return "part_" + index;
        }
        String clean = raw.replaceAll("[^A-Za-z0-9_-]", "_");
        if (clean.isEmpty()) {
            clean = "part_" + index;
        }
        return clean.length() > 48 ? clean.substring(0, 48) : clean;
    }

    private static String uniqueId(Set<String> usedIds, String base) {
        if (!usedIds.contains(base)) {
            return base;
        }
        for (int i = 2; i < 1000; i++) {
            String candidate = base + "_" + i;
            if (!usedIds.contains(candidate) && candidate.length() <= 64) {
                return candidate;
            }
        }
        return base + "_" + System.nanoTime() % 100000;
    }

    private static Set<String> bpIds(List<PartEntry> parts) {
        Set<String> s = new HashSet<>();
        for (PartEntry e : parts) {
            s.add(e.part().id());
        }
        return s;
    }

    private static String uniqueAnimPath(Map<String, JsonObject> anims, String base) {
        if (!anims.containsKey(base)) {
            return base;
        }
        String prefix = base.substring(0, base.length() - 5);
        for (int i = 2; i < 1000; i++) {
            String candidate = prefix + "_" + i + ".json";
            if (!anims.containsKey(candidate)) {
                return candidate;
            }
        }
        return prefix + "_" + System.nanoTime() % 100000 + ".json";
    }

    private static String meshKeyFromPath(String path, String fallback) {
        if (path != null && path.startsWith("meshes/") && path.endsWith(".json")) {
            String s = path.substring(7, path.length() - 5);
            if (!s.isEmpty()) {
                return s;
            }
        }
        return fallback;
    }

    private static float round4(float v) {
        return Math.round(v * 10000f) / 10000f;
    }
}
