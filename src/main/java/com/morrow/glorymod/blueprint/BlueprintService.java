package com.morrow.glorymod.blueprint;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.geometry.MeshOps;
import com.morrow.glorymod.geometry.ObjImporter;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.net.payload.S2CNoticePayload;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.workbench.BenchEffects;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import com.morrow.glorymod.workbench.WorkbenchSession;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * M8 蓝图编辑器服务端权威逻辑：导入 .gfblueprint、执行 C2S 结构化编辑操作（部件/文件夹/网格/UV/形态/锚点/撤销快照恢复）。
 *
 * <p>所有入口在服务端主线程调用，先校验会话处于 EDITING 且无进行中的迷宫/替换/打磨挑战，
 * 再通过 {@link BlueprintEdits} / {@link MeshOps} 纯函数生成新状态，最后一次性 {@code setSession} 同步。</p>
 */
public final class BlueprintService {

    private BlueprintService() {
    }

    private static void notice(ServerPlayer player, String key, String detail, boolean error) {
        PacketDistributor.sendToPlayer(player, new S2CNoticePayload(key, detail == null ? "" : detail, error));
    }

    /** 会话是否允许编辑蓝图（无挑战进行中）。 */
    public static boolean canEdit(WeaponWorkbenchBlockEntity be) {
        WorkbenchSession s = be.session();
        return s.phase() == WorkbenchSession.Phase.EDITING
                && be.pendingMaze() == null && be.pendingReplace() == null && be.pendingPolish() == null;
    }

    /** 精修模式（主手持成品银武）禁止任何蓝图会话编辑。 */
    public static boolean canEdit(ServerPlayer player, WeaponWorkbenchBlockEntity be) {
        boolean designTable = isDesignTable(be);
        return (designTable || !(player.getMainHandItem().getItem() instanceof com.morrow.glorymod.weapon.ModularWeaponItem))
                && canEdit(be);
    }

    /** 锻造台（组装页）禁止的形状/结构编辑操作：几何网格除材质组外的修改、变换/预算/槽位/部件增删与结构链接。 */
    private static boolean isShapeEditOp(String op) {
        return switch (op) {
            case "add_part", "remove_part", "rename_part", "set_parent", "set_slot", "set_part_template", "set_transform",
                 "set_budget", "set_allow_floating", "link_parts", "clear_links",
                 "mesh_cube", "mesh_scale", "mesh_move_vertex", "mesh_extrude", "mesh_remove_face",
                 "mesh_add_face", "mesh_add_edge_vertex", "import_mesh" -> true;
            default -> false;
        };
    }

    public static boolean isDesignTable(WeaponWorkbenchBlockEntity be) {
        return be.getBlockState().getBlock() instanceof com.morrow.glorymod.workbench.BlueprintTableBlock;
    }

    // ------------------------------------------------------------------ 导入蓝图（客户端上传 ZIP 字节）

    public static void importZip(ServerPlayer player, WeaponWorkbenchBlockEntity be, byte[] zipBytes) {
        if (!canEdit(player, be)) {
            notice(player, "glory_forge.msg.refine_shape_locked", "", true);
            return;
        }
        if (zipBytes == null || zipBytes.length == 0 || zipBytes.length > BlueprintIO.MAX_ZIP_BYTES) {
            notice(player, "glory_forge.msg.bp_import_failed", "size_limit", true);
            return;
        }
        Blueprint bp;
        try {
            bp = BlueprintIO.read(zipBytes);
        } catch (BlueprintException e) {
            notice(player, "glory_forge.msg.bp_import_failed", e.error().name(), true);
            return;
        }
        if (bp.parts().size() > BlueprintEdits.MAX_PARTS) {
            notice(player, "glory_forge.msg.bp_import_failed", "too_many_parts", true);
            return;
        }
        if (GloryData.weaponType(bp.manifest().primaryWeaponType()) == null) {
            notice(player, "glory_forge.msg.bp_import_failed", "unknown_weapon_type:" + bp.manifest().primaryWeaponType(), true);
            return;
        }
        bp = BlueprintEdits.syncMagicBudgets(sanitizeForms(bp));
        // 导入 = 导入设计（几何/UV/形态/预算/模板/链接），不白嫖材料：fills 清空，玩家在会话中从背包填充。
        List<PartState> freshParts = BlueprintEdits.freshPartStatesForImport(bp);
        // 蓝图内声明 fills 作为配方写回蓝图副本（导出时保留蓝图配方参考），但会话 PartState.fills 从 0 开始。
        WorkbenchSession next = be.session()
                .withBlueprint(bp, freshParts)
                .withHandAnchor(WorkbenchSession.defaultHandAnchorId(freshParts));
        be.setSession(next);
        notice(player, "glory_forge.msg.bp_imported", bp.manifest().name(), false);
    }

    private static Blueprint sanitizeForms(Blueprint bp) {
        List<com.morrow.glorymod.blueprint.BlueprintFormRef> validForms = new ArrayList<>();
        for (var f : bp.manifest().forms()) {
            if (GloryData.weaponType(f.weaponType()) != null) {
                validForms.add(f);
            }
        }
        if (validForms.isEmpty()) {
            validForms.add(new BlueprintFormRef(bp.manifest().primaryWeaponType(), bp.manifest().primaryWeaponType(), Optional.empty()));
        }
        List<String> allIds = new ArrayList<>();
        for (var e : bp.parts()) {
            allIds.add(e.part().id());
        }
        for (int i = 0; i < validForms.size(); i++) {
            var f = validForms.get(i);
            if (f.dual().isPresent() && f.dual().get().validate(allIds) != null) {
                validForms.set(i, new BlueprintFormRef(f.formId(), f.weaponType(), f.switchAnimation(), Optional.empty()));
            }
        }
        var m = bp.manifest();
        var nm = new BlueprintManifest(m.formatVersion(), m.id(), m.name(), m.author(), m.primaryWeaponType(),
                List.copyOf(validForms), m.slotTemplates(), m.requiredSlots(), m.parts(), m.iconPng(), m.partTemplates(), m.stowed());
        return new Blueprint(nm, bp.parts(), bp.meshes(), bp.animations());
    }

    /** 若会话尚无蓝图，把现有 PartState（如演示部件）升级为蓝图会话。 */
    private static WorkbenchSession ensureDraft(WeaponWorkbenchBlockEntity be) {
        WorkbenchSession s = be.session();
        if (s.blueprint().isPresent()) {
            return s;
        }
        ResourceLocation id = s.blueprintId().orElse(ResourceLocation.fromNamespaceAndPath("glory_forge", "workbench_draft"));
        String name = id.getPath();
        Blueprint bp = s.parts().isEmpty()
                ? BlueprintEdits.createEmpty(id, name, s.weaponType())
                : BlueprintEdits.fromPartStates(s.parts(), id, name, s.weaponType(), s.requiredSlots());
        List<PartState> rebuilt = BlueprintEdits.toPartStates(bp, s.parts());
        s = s.withBlueprint(bp, rebuilt);
        be.setSession(s);
        return s;
    }

    // ------------------------------------------------------------------ 结构化编辑操作

    public static void applyOp(ServerPlayer player, WeaponWorkbenchBlockEntity be, String op, String json) {
        if (op == null || op.isEmpty() || op.length() > 32 || json == null || json.length() > 1_000_000) {
            return;
        }
        if (!canEdit(player, be)) {
            notice(player, "glory_forge.msg.refine_shape_locked", "", true);
            return;
        }
        JsonObject args;
        try {
            JsonElement parsed = JsonParser.parseString(json.isEmpty() ? "{}" : json);
            if (!parsed.isJsonObject()) {
                return;
            }
            args = parsed.getAsJsonObject();
        } catch (JsonParseException e) {
            notice(player, "glory_forge.msg.bp_edit_failed", "invalid_json", true);
            return;
        }

        boolean designTable = isDesignTable(be);
        if (designTable && ("uv_set".equals(op) || "uv_atlas".equals(op))) {
            notice(player, "glory_forge.msg.bp_edit_failed", "UV 请在武器锻造台绘制", true);
            return;
        }
        if (!designTable && isShapeEditOp(op)) {
            notice(player, "glory_forge.msg.bp_edit_failed", "组装（锻造）页面只允许预览外形与设定材料/UV，不允许修改部件形状", true);
            return;
        }

        // 无需已有蓝图的入口
        switch (op) {
            case "create" -> {
                String name = str(args, "name", "New Blueprint");
                if (name.length() > 64) {
                    name = name.substring(0, 64);
                }
                ResourceLocation wt = rl(str(args, "weaponType", be.session().weaponType().toString()));
                if (wt == null || GloryData.weaponType(wt) == null) {
                    notice(player, "glory_forge.msg.bp_edit_failed", "unknown_weapon_type", true);
                    return;
                }
                String draftPath = uniqueDraftPath(be, name) + "_" + Long.toHexString(System.currentTimeMillis() % 1_000_000L);
                Blueprint bp = BlueprintEdits.createEmpty(
                        ResourceLocation.fromNamespaceAndPath("glory_forge", draftPath), name, wt);
                bp = BlueprintEdits.withAuthor(bp, player.getGameProfile().getName()).orElse(bp);
                be.setSession(be.session().withBlueprint(bp, List.of()));
                BlueprintLibrary.saveToLibrary(bp);
                notice(player, "glory_forge.msg.bp_created", name, false);
                return;
            }
            case "set_base" -> {
                // docs/60 M2（修订）：剑胚在组装阶段选择（每个台面会话一份），不写进蓝图，同一蓝图可换不同剑胚锻造
                String raw = str(args, "baseId", "");
                WorkbenchSession cur = be.session();
                if (raw.isEmpty()) {
                    be.setSession(cur.withBaseId(null));
                    notice(player, "glory_forge.msg.base_cleared", "", false);
                    return;
                }
                ResourceLocation baseId = rl(raw);
                var baseDef = baseId == null ? null : com.morrow.glorymod.blueprint.WeaponBaseConfig.get(baseId);
                if (baseDef == null || !WeaponBaseRules.matchesType(baseDef, cur.weaponType())) {
                    notice(player, "glory_forge.msg.bp_edit_failed", "unknown_base", true);
                    return;
                }
                be.setSession(cur.withBaseId(baseId));
                notice(player, "glory_forge.msg.base_selected", baseDef.displayName(), false);
                return;
            }
            case "load_library_blueprint" -> {
                String libJson = str(args, "json", "");
                if (libJson.isEmpty() || libJson.length() > 1_000_000) {
                    return;
                }
                Optional<Blueprint> libBp = BlueprintIO.fromJsonString(libJson);
                if (libBp.isEmpty() || GloryData.weaponType(libBp.get().manifest().primaryWeaponType()) == null) {
                    notice(player, "glory_forge.msg.bp_import_failed", "invalid_library_json", true);
                    return;
                }
                Blueprint b = BlueprintEdits.syncMagicBudgets(libBp.get());
                List<PartState> parts = BlueprintEdits.toPartStates(b, be.session().parts());
                be.setSession(be.session().withBlueprint(b, parts)
                        .withHandAnchor(WorkbenchSession.defaultHandAnchorId(parts)));
                notice(player, "glory_forge.msg.bp_restored", b.manifest().name(), false);
                return;
            }
            case "lithograph_weapon" -> {
                // docs/60 M1：战利品/成品 3D 武器 → 消耗武器 → 蓝图（记录网格/部件/材料/形态/握姿；不继承精修/品质）
                if (!designTable) {
                    notice(player, "glory_forge.msg.lithograph_failed", "not_design_table", true);
                    return;
                }
                net.minecraft.world.item.ItemStack hand = player.getMainHandItem();
                String pathBase = "relic_" + Long.toString(System.currentTimeMillis() & 0xFFFFFFFL, 36);
                WeaponBlueprint.Result converted = WeaponBlueprint.fromWeaponStack(
                        hand, pathBase, "", player.getGameProfile().getName());
                if (!converted.ok()) {
                    notice(player, "glory_forge.msg.lithograph_failed", converted.error(), true);
                    return;
                }
                Blueprint bp = converted.blueprint();
                byte[] encoded = com.morrow.glorymod.workbench.PaperPlans.encode(bp);
                if (encoded == null || encoded.length > com.morrow.glorymod.workbench.PaperPlans.LIMIT) {
                    notice(player, "glory_forge.msg.lithograph_failed", "too_large", true);
                    return;
                }
                com.morrow.glorymod.weapon.WeaponMeshes wm = hand.get(com.morrow.glorymod.registry.ModDataComponents.WEAPON_MESHES.get());
                List<PartState> fresh = BlueprintEdits.toPartStates(bp, List.of());
                String anchor = wm == null || wm.handAnchorPartId() == null ? "" : wm.handAnchorPartId();
                final String anchorCheck = anchor;
                if (anchor.isEmpty() || fresh.stream().noneMatch(p -> p.partId().equals(anchorCheck))) {
                    anchor = WorkbenchSession.defaultHandAnchorId(fresh);
                }
                TransformData pose = wm == null ? TransformData.IDENTITY : wm.handPoseOffset();
                net.minecraft.world.item.ItemStack plan = com.morrow.glorymod.workbench.PaperPlans.createPlanItem(bp, anchor, pose);
                if (plan == null) {
                    notice(player, "glory_forge.msg.lithograph_failed", "too_large", true);
                    return;
                }
                if (!player.isCreative()) {
                    hand.shrink(1);
                }
                if (!player.getInventory().add(plan)) {
                    player.drop(plan, false);
                }
                player.getInventory().setChanged();
                for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                    player.connection.send(new net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket(
                            -2, 0, i, player.getInventory().getItem(i).copy()));
                }
                BlueprintLibrary.saveToLibrary(bp);
                be.setSession(be.session().withBlueprint(bp, fresh)
                        .withHandAnchor(anchor).withHandPoseOffset(pose));
                BenchEffects.signal(be, BenchEffects.DONE);
                notice(player, "glory_forge.msg.lithographed", bp.manifest().name(), false);
                return;
            }
            case "set_part_material" -> {
                if (designTable) {
                    notice(player, "glory_forge.msg.bp_edit_failed", "请在武器锻造台设定制作材料", true);
                    return;
                }
                WorkbenchSession cs = be.session();
                String pid = str(args, "partId", "");
                PartState part = cs.part(pid);
                ResourceLocation matId = rl(str(args, "materialId", ""));
                MaterialDef md = matId == null ? null : GloryData.material(matId);
                if (part == null || md == null) {
                    notice(player, "glory_forge.msg.invalid_material", "", true);
                    return;
                }
                com.morrow.glorymod.config.data.PartTemplateDef tpl = GloryData.partTemplate(part.templateId());
                if (!com.morrow.glorymod.material.PartMaterialRules.allowsMaterial(part, tpl, matId, md)) {
                    notice(player, "glory_forge.msg.invalid_material", "not allowed by part material whitelist/magic tag", true);
                    return;
                }
                int vol = integer(args, "volumeMb", part.budgetMb());
                if (vol <= 0) {
                    vol = part.budgetMb();
                }
                vol = Math.min(vol, part.budgetMb());
                String form = str(args, "form", "ingot");
                // 按材料标签消耗规则决定形态（金属 <=288 锭 / >288 块；木材原木；魔法独立；其他每 144 对应物品）
                String effForm = com.morrow.glorymod.material.MaterialCostRules.effectiveForm(md, form, vol);
                if (effForm == null || md.items().get(effForm) == null) {
                    notice(player, "glory_forge.msg.invalid_material", "form missing", true);
                    return;
                }
                String grp = str(args, "group", "").trim();
                Optional<WorkbenchSession> ns = cs.withPartMaterialFills(pid, List.of(
                        new com.morrow.glorymod.part.MaterialFill(matId, vol, grp.isEmpty() ? null : grp, effForm)));
                if (ns.isEmpty()) {
                    notice(player, "glory_forge.msg.fill_failed", "", true);
                    return;
                }
                be.setSession(ns.get());
                BenchEffects.signal(be, BenchEffects.WORK);
                notice(player, "glory_forge.msg.filled", matId.getPath() + " " + vol + "mb", false);
                return;
            }
            case "import_zip_bytes" -> {
                // 兼容文本通道携带 base64 的入口（常规路径走 C2SImportBlueprintPayload 原始字节）
                String b64 = str(args, "zipBase64", "");
                if (b64.isEmpty()) {
                    return;
                }
                try {
                    byte[] zip = java.util.Base64.getDecoder().decode(b64);
                    importZip(player, be, zip);
                } catch (IllegalArgumentException ex) {
                    notice(player, "glory_forge.msg.bp_import_failed", "base64", true);
                }
                return;
            }
            case "restore_snapshot" -> {
                String snap = str(args, "snapshot", "");
                if (snap.length() > 1_000_000) {
                    return;
                }
                Optional<Blueprint> restoredOpt = BlueprintIO.fromJsonString(snap);
                if (restoredOpt.isEmpty()) {
                    notice(player, "glory_forge.msg.bp_edit_failed", "snapshot", true);
                    return;
                }
                Blueprint restored = BlueprintEdits.syncMagicBudgets(sanitizeForms(restoredOpt.get()));
                if (GloryData.weaponType(restored.manifest().primaryWeaponType()) == null) {
                    return;
                }
                WorkbenchSession s = be.session();
                // 保留当前同 partId 的 fills 与 polish（撤销不会退回/复制材料）
                List<PartState> parts = BlueprintEdits.toPartStates(restored, s.parts());
                be.setSession(s.withBlueprint(restored, parts));
                notice(player, "glory_forge.msg.bp_restored", "", false);
                return;
            }
            case "set_stowed" -> {
                // docs/60 M4：入鞘展示（挂点 + 相对姿态；anchor 为空/none 表示清除）
                Blueprint cur = be.session().blueprint().orElse(null);
                if (cur == null) {
                    return;
                }
                String anchor = str(args, "anchor", "");
                Blueprint next;
                if (anchor.isBlank() || "none".equalsIgnoreCase(anchor)) {
                    next = BlueprintEdits.withStowed(cur, null).orElse(cur);
                } else {
                    if (!BlueprintStowed.ANCHORS.contains(anchor)) {
                        return;
                    }
                    TransformData t = new TransformData(
                            fl(args, "px", 0f), fl(args, "py", 0f), fl(args, "pz", 0f),
                            fl(args, "qx", 0f), fl(args, "qy", 0f), fl(args, "qz", 0f), fl(args, "qw", 1f),
                            1f, 1f, 1f);
                    if (!TransformData.isValid(t) || Math.abs(t.px()) > 4f || Math.abs(t.py()) > 4f
                            || Math.abs(t.pz()) > 4f) {
                        return;
                    }
                    next = BlueprintEdits.withStowed(cur, new BlueprintStowed(anchor, t)).orElse(cur);
                }
                WorkbenchSession ss = be.session();
                be.setSession(ss.withBlueprint(next, ss.parts()));
                return;
            }
            case "set_hand_anchor" -> {
                String partId = str(args, "partId", "");
                if (!partId.isEmpty() && be.session().part(partId) == null) {
                    return;
                }
                be.setSession(be.session().withHandAnchor(partId));
                return;
            }
            case "set_hand_pose" -> {
                TransformData t = new TransformData(
                        fl(args, "px", 0f), fl(args, "py", 0f), fl(args, "pz", 0f),
                        fl(args, "qx", 0f), fl(args, "qy", 0f), fl(args, "qz", 0f), fl(args, "qw", 1f),
                        1f, 1f, 1f);
                if (TransformData.isValid(t) && Math.abs(t.px()) <= 4f && Math.abs(t.py()) <= 4f && Math.abs(t.pz()) <= 4f) {
                    be.setSession(be.session().withHandPoseOffset(t));
                }
                return;
            }
            case "clear_fills" -> {
                String partId = str(args, "partId", "");
                WorkbenchSession cs = be.session();
                List<PartState> np = new ArrayList<>();
                for (PartState ps : cs.parts()) {
                    np.add(partId.isEmpty() || ps.partId().equals(partId) ? ps.withFills(List.of()) : ps);
                }
                Blueprint bpNow = cs.blueprint().orElse(null);
                if (bpNow != null) {
                    bpNow = BlueprintEdits.syncBlueprintFromParts(bpNow, np);
                }
                be.setSession(new WorkbenchSession(cs.blueprintId(), cs.weaponType(), cs.requiredSlots(), np,
                        cs.phase(), cs.revision() + 1, Optional.ofNullable(bpNow), cs.handAnchorPartId(), cs.handPoseOffset(),
                        cs.baseId()));
                notice(player, "glory_forge.msg.fills_cleared", "", false);
                return;
            }
            case "rename_part" -> {
                WorkbenchSession s = ensureDraft(be);
                String oldId = str(args, "oldId", "");
                String newId = str(args, "newId", "");
                Optional<Blueprint> next = BlueprintEdits.renamePart(s.blueprint().orElseThrow(), oldId, newId);
                if (next.isEmpty()) {
                    notice(player, "glory_forge.msg.bp_edit_failed", "rename_part", true);
                    return;
                }
                List<PartState> prevMapped = new ArrayList<>(s.parts().size());
                for (PartState ps : s.parts()) {
                    prevMapped.add(ps.partId().equals(oldId) ? ps.withPartId(newId) : ps);
                }
                WorkbenchSession updated = s.withBlueprint(next.get(), BlueprintEdits.toPartStates(next.get(), prevMapped));
                if (s.handAnchorPartId().equals(oldId)) {
                    updated = updated.withHandAnchor(newId);
                }
                be.setSession(updated);
                return;
            }
            default -> {
            }
        }

        // 其余操作需要蓝图草稿（空会话自动由现有部件升级）
        WorkbenchSession current = ensureDraft(be);
        Blueprint bp = current.blueprint().orElseThrow();

        // 自定义 2D 物品图标（仅蓝图绘制台；上传/清除后同步成品组装写入 WEAPON_ICON 组件）
        if ("set_icon".equals(op)) {
            if (!designTable) {
                notice(player, "glory_forge.msg.bp_edit_failed", "物品图标只能在蓝图绘制台设置", true);
                return;
            }
            String icon = str(args, "icon", "");
            if (!icon.isEmpty()) {
                try {
                    WeaponIconData.decodeAndValidate(icon);
                } catch (IllegalArgumentException ex) {
                    notice(player, "glory_forge.msg.bp_edit_failed", ex.getMessage(), true);
                    return;
                }
            }
            Optional<Blueprint> iconResult = BlueprintEdits.withIcon(bp, icon);
            if (iconResult.isPresent()) {
                applyBlueprintUpdate(be, current, iconResult.get());
            } else {
                notice(player, "glory_forge.msg.bp_edit_failed", "图标设置失败", true);
            }
            return;
        }

        // 核心槽位只允许一个部件：设置槽位/切换模板/新建部件占用核心槽位时若已被其它部件占用则明确拒绝
        if ("set_slot".equals(op) || "add_part".equals(op) || "set_part_template".equals(op)) {
            String pid = str(args, "partId", "");
            String slot = null;
            if ("set_slot".equals(op) || "add_part".equals(op)) {
                slot = str(args, "slot", "");
            } else {
                ResourceLocation tplId = rl(str(args, "template", ""));
                PartTemplateDef tpl = tplId == null ? null : GloryData.partTemplate(tplId);
                if (tpl != null && BlueprintEdits.isValidSlot(tpl.slot())) {
                    slot = tpl.slot();
                }
            }
            if (slot != null && BlueprintEdits.isCoreSlotConflict(bp, pid, slot)) {
                notice(player, "glory_forge.msg.bp_edit_failed",
                        "核心槽位只允许一个部件（其余部件请作为子部件使用其他槽位）", true);
                return;
            }
        }

        Optional<Blueprint> result = switch (op) {
            case "add_part" -> {
                String partId = str(args, "partId", "");
                String slot = str(args, "slot", "");
                ResourceLocation tpl = rl(str(args, "template", ""));
                int budget = integer(args, "budgetMb", 1000);
                Optional<String> parent = optStr(args, "parent");
                float[] size = optVec3(args, "size");
                Optional<String> connectTo = optStr(args, "connectTo");
                if (tpl == null || GloryData.partTemplate(tpl) == null) {
                    yield Optional.empty();
                }
                com.morrow.glorymod.geometry.PartShapeParams shapeParams =
                        com.morrow.glorymod.geometry.PartShapeParams.fromJson(args, size);
                boolean cubeShape = shapeParams.shape() == com.morrow.glorymod.geometry.PartShape.CUBE;
                Optional<Blueprint> added = BlueprintEdits.addPart(bp, partId, slot, tpl,
                        cubeShape ? budget : 0, parent, size, connectTo, shapeParams);
                if (added.isPresent() && args.has("allowFloating")) {
                    yield BlueprintEdits.withPartAllowFloating(added.get(), partId, bool(args, "allowFloating", false));
                }
                yield added;
            }
            case "remove_part" -> BlueprintEdits.removePart(bp, str(args, "partId", ""));
            case "set_parent" -> BlueprintEdits.setParent(bp, str(args, "partId", ""), optStr(args, "parent"));
            // 体积预算已改为由几何自动计算：服务端不再接受手动改预算（旧协议/脚本传入一律拒绝）
            case "set_budget" -> Optional.empty();
            // 自定义部件模板与模板复制（docs/54-C）：绘制台与锻造台均可用；模板随蓝图 manifest 保存/同步
            case "save_part_template" -> {
                String pid = str(args, "partId", "");
                var ps = current.part(pid);
                List<BlueprintFill> runtimeFills = null;
                if (ps != null && !ps.fills().isEmpty()) {
                    runtimeFills = new ArrayList<>();
                    for (var f : ps.fills()) {
                        runtimeFills.add(new BlueprintFill(f.materialId(), f.volumeMb(),
                                Optional.ofNullable(f.group()), Optional.ofNullable(f.form())));
                    }
                }
                yield BlueprintEdits.savePartTemplate(bp, pid, runtimeFills);
            }
            case "copy_part_template" -> BlueprintEdits.copyPartTemplate(bp, str(args, "templateId", ""),
                    integer(args, "count", 1));
            case "remove_part_template" -> BlueprintEdits.removePartTemplate(bp, str(args, "templateId", ""));
            case "set_allow_floating" -> BlueprintEdits.withPartAllowFloating(bp, str(args, "partId", ""), bool(args, "allowFloating", false));
            case "set_slot" -> BlueprintEdits.withPartSlot(bp, str(args, "partId", ""), str(args, "slot", ""));
            case "set_part_template" -> BlueprintEdits.withPartTemplate(bp, str(args, "partId", ""),
                    rl(str(args, "template", "")));
            case "set_part_color" -> {
                String pid = str(args, "partId", "");
                com.morrow.glorymod.part.PartConfig cur = bp.partById(pid)
                        .map(BlueprintPart::config).orElse(com.morrow.glorymod.part.PartConfig.DEFAULT);
                yield BlueprintEdits.withPartConfig(bp, pid, cur.withColor(integer(args, "color", 0xFF64B5F6)));
            }
            case "set_required_slot" -> Optional.of(BlueprintEdits.withRequiredSlot(bp, str(args, "slot", ""), bool(args, "required", false)));
            case "set_transform" -> {
                TransformData t = new TransformData(
                        fl(args, "px", 0f), fl(args, "py", 0f), fl(args, "pz", 0f),
                        fl(args, "qx", 0f), fl(args, "qy", 0f), fl(args, "qz", 0f), fl(args, "qw", 1f),
                        fl(args, "sx", 1f), fl(args, "sy", 1f), fl(args, "sz", 1f));
                yield BlueprintEdits.withPartTransform(bp, str(args, "partId", ""), t);
            }
            case "link_parts" -> BlueprintEdits.linkParts(bp, str(args, "fromPartId", ""), str(args, "fromPort", ""),
                    str(args, "toPartId", ""), str(args, "toPort", ""));
            case "clear_links" -> BlueprintEdits.clearLinks(bp, str(args, "partId", ""));
            case "add_form" -> {
                ResourceLocation fid = rl(str(args, "formId", ""));
                ResourceLocation wt = rl(str(args, "weaponType", ""));
                if (fid == null || wt == null || GloryData.weaponType(wt) == null) {
                    yield Optional.empty();
                }
                yield BlueprintEdits.addForm(bp, fid, wt);
            }
            case "remove_form" -> {
                ResourceLocation fid = rl(str(args, "formId", ""));
                yield fid == null ? Optional.empty() : BlueprintEdits.removeForm(bp, fid);
            }
            case "set_form_animation" -> applyFormAnimation(current, bp, args);
            case "set_form_dual" -> {
                // docs/60 M5：形态双持分组（enabled=false 清除；enabled=true 写 offhandParts/anchor/pose）
                ResourceLocation fid = rl(str(args, "formId", ""));
                if (fid == null) {
                    yield Optional.empty();
                }
                if (!bool(args, "enabled", true)) {
                    yield BlueprintEdits.withFormDual(bp, fid, null);
                }
                List<String> left = strList(args, "offhandParts");
                String anchor = str(args, "offhandAnchorPartId", "");
                TransformData pose = new TransformData(
                        fl(args, "px", 0f), fl(args, "py", 0f), fl(args, "pz", 0f),
                        fl(args, "qx", 0f), fl(args, "qy", 0f), fl(args, "qz", 0f), fl(args, "qw", 1f),
                        1f, 1f, 1f);
                if (!TransformData.isValid(pose) || Math.abs(pose.px()) > 4f || Math.abs(pose.py()) > 4f
                        || Math.abs(pose.pz()) > 4f) {
                    yield Optional.empty();
                }
                yield BlueprintEdits.withFormDual(bp, fid,
                        new com.morrow.glorymod.weapon.DualWield(left, anchor, pose));
            }
            case "set_primary_weapon" -> {
                ResourceLocation wt = rl(str(args, "weaponType", ""));
                if (wt == null || GloryData.weaponType(wt) == null) {
                    yield Optional.empty();
                }
                // 必需槽位/槽位模板/基础形态都在 setPrimaryWeaponType 内按新模板整体重建（旧模板槽位如 axe_head 会被剔除）
                yield BlueprintEdits.setPrimaryWeaponType(bp, wt);
            }
            case "rename_blueprint" -> BlueprintEdits.renameBlueprint(bp, str(args, "name", ""));

            // 网格与 UV 操作
            case "mesh_cube", "mesh_scale", "mesh_move_vertex", "mesh_extrude", "mesh_remove_face",
                 "mesh_add_face", "mesh_face_group", "mesh_add_edge_vertex", "uv_set", "uv_atlas" -> applyMeshOp(bp, op, args);
            case "import_mesh" -> applyImportMesh(bp, args);

            default -> Optional.empty();
        };

        if (result.isPresent()) {
            applyBlueprintUpdate(be, current, result.get());
            if (designTable) BenchEffects.signal(be, BenchEffects.WORK);
            if ("set_primary_weapon".equals(op)) {
                // 切换模板后默认手持锚点重置为 grip（无 grip 则 handle/首个部件）
                WorkbenchSession after = be.session();
                String defAnchor = WorkbenchSession.defaultHandAnchorId(after.parts());
                if (!defAnchor.equals(after.handAnchorPartId())) {
                    be.setSession(after.withHandAnchor(defAnchor));
                }
            }
        } else {
            BenchEffects.signal(be, BenchEffects.FAIL);
            notice(player, "glory_forge.msg.bp_edit_failed", op, true);
        }
    }

    public static void applyBlueprintUpdate(WeaponWorkbenchBlockEntity be, WorkbenchSession current, Blueprint newBp) {
        Blueprint synced = BlueprintEdits.syncMagicBudgets(newBp);
        List<PartState> parts = BlueprintEdits.toPartStates(synced, current.parts());
        be.setSession(current.withBlueprint(synced, parts));
        if (!isImplicitDraft(synced)) {
            BlueprintLibrary.saveToLibrary(synced);
        }
    }

    /** 历史会话自动升级出的隐式草稿（workbench_draft）不写入本地蓝图文件，避免出现在“选择蓝图”列表里。 */
    private static boolean isImplicitDraft(Blueprint bp) {
        return bp != null && "glory_forge".equals(bp.manifest().id().getNamespace())
                && "workbench_draft".equals(bp.manifest().id().getPath());
    }

    private static List<String> strList(JsonObject obj, String key) {
        List<String> out = new ArrayList<>();
        JsonElement e = obj.get(key);
        if (e != null && e.isJsonArray()) {
            for (JsonElement el : e.getAsJsonArray()) {
                if (el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
                    String s = el.getAsString();
                    if (s.length() <= 80 && out.size() < 64) {
                        out.add(s);
                    }
                }
            }
        }
        return out;
    }

    private static Optional<Blueprint> applyMeshOp(Blueprint bp, String op, JsonObject args) {
        String partId = str(args, "partId", "");
        PartMeshData mesh = BlueprintEdits.partMesh(bp, partId).orElse(null);
        if (mesh == null) {
            return Optional.empty();
        }
        Optional<PartMeshData> edited = switch (op) {
            case "mesh_cube" -> MeshOps.resetCube(mesh, fl(args, "w", 0.2f), fl(args, "h", 0.8f), fl(args, "d", 0.1f));
            case "mesh_scale" -> MeshOps.scaleMesh(mesh, fl(args, "sx", 1f), fl(args, "sy", 1f), fl(args, "sz", 1f));
            case "mesh_move_vertex" -> MeshOps.moveVertex(mesh, integer(args, "vertexIndex", -1),
                    fl(args, "x", 0f), fl(args, "y", 0f), fl(args, "z", 0f));
            case "mesh_extrude" -> MeshOps.extrudeFace(mesh, integer(args, "faceIndex", -1), fl(args, "distance", 0f));
            case "mesh_remove_face" -> MeshOps.removeFace(mesh, integer(args, "faceIndex", -1));
            case "mesh_add_face" -> {
                List<Integer> idx = new ArrayList<>();
                JsonElement el = args.get("indices");
                if (el != null && el.isJsonArray()) {
                    for (JsonElement ie : el.getAsJsonArray()) {
                        if (!ie.isJsonPrimitive() || !ie.getAsJsonPrimitive().isNumber()) {
                            yield Optional.empty();
                        }
                        idx.add(ie.getAsInt());
                    }
                } else {
                    yield Optional.empty();
                }
                yield MeshOps.addFace(mesh, idx, str(args, "group", "body"));
            }
            case "mesh_face_group" -> MeshOps.setFaceGroup(mesh, integer(args, "faceIndex", -1), str(args, "group", "body"));
            case "mesh_add_edge_vertex" -> {
                int v0 = integer(args, "v0", -1);
                int v1 = integer(args, "v1", -1);
                boolean hasPos = args.has("x") && args.get("x") != null && args.get("x").isJsonPrimitive()
                        && args.has("y") && args.get("y") != null && args.get("y").isJsonPrimitive()
                        && args.has("z") && args.get("z") != null && args.get("z").isJsonPrimitive();
                if (hasPos) {
                    yield MeshOps.insertVertexOnEdgeAt(mesh, v0, v1,
                            fl(args, "x", 0f), fl(args, "y", 0f), fl(args, "z", 0f));
                }
                yield MeshOps.insertVertexOnEdge(mesh, v0, v1, fl(args, "t", 0.5f));
            }
            case "uv_set" -> MeshOps.setUvFace(mesh, integer(args, "faceIndex", -1),
                    fl(args, "u0", 0f), fl(args, "v0", 0f), fl(args, "u1", 1f), fl(args, "v1", 1f), integer(args, "rot", 0));
            case "uv_atlas" -> {
                String atlas = str(args, "atlas", "");
                if (atlas.length() > 160) {
                    yield Optional.empty();
                }
                yield Optional.of(MeshOps.setUvAtlas(mesh, atlas));
            }
            default -> Optional.empty();
        };
        return edited.flatMap(m -> BlueprintEdits.withPartMesh(bp, partId, m));
    }

    /** 保存某形态的切换动画 JSON（tracks 关键帧 + durationTicks + commit_form 标记），服务端严格净化后写回蓝图。 */
    /** docs/60 M6：外部导入（OBJ + 可选 PNG base64）→ 校验（服务端重跑 ObjImporter）→ 替换部件网格。 */
    private static Optional<Blueprint> applyImportMesh(Blueprint bp, JsonObject args) {
        String partId = str(args, "partId", "");
        if (partId.isEmpty() || bp.partById(partId).isEmpty()) {
            return Optional.empty();
        }
        String obj = str(args, "obj", "");
        String pngB64 = str(args, "pngBase64", "");
        byte[] png = null;
        if (!pngB64.isEmpty()) {
            if (pngB64.length() > 100_000) {
                return Optional.empty();
            }
            try {
                png = java.util.Base64.getDecoder().decode(pngB64);
            } catch (IllegalArgumentException ex) {
                return Optional.empty();
            }
        }
        float targetLength = fl(args, "targetLength", ObjImporter.DEFAULT_TARGET_LENGTH);
        boolean tintFromMaterial = bool(args, "tintFromMaterial", true);
        ObjImporter.Result res = ObjImporter.importMesh(obj, png, targetLength, tintFromMaterial);
        if (!res.ok()) {
            return Optional.empty();
        }
        return BlueprintEdits.withPartMesh(bp, partId, res.mesh());
    }

    private static Optional<Blueprint> applyFormAnimation(WorkbenchSession current, Blueprint bp, JsonObject args) {
        String fidStr = str(args, "formId", "");
        if (fidStr.isEmpty() || fidStr.length() > 128) {
            return Optional.empty();
        }
        BlueprintFormRef targetRef = null;
        for (BlueprintFormRef r : bp.manifest().forms()) {
            if (r.formId().toString().equals(fidStr)) {
                targetRef = r;
                break;
            }
        }
        if (targetRef == null) {
            return Optional.empty();
        }
        com.google.gson.JsonObject rawAnim = null;
        JsonElement animEl = args.get("anim");
        if (animEl != null && animEl.isJsonObject()) {
            rawAnim = animEl.getAsJsonObject();
        } else if (animEl != null && animEl.isJsonPrimitive()) {
            String text = animEl.getAsString();
            if (text.length() > 150_000) {
                return Optional.empty();
            }
            try {
                rawAnim = JsonParser.parseString(text).getAsJsonObject();
            } catch (RuntimeException ex) {
                return Optional.empty();
            }
        }
        if (rawAnim == null || rawAnim.toString().length() > 150_000) {
            return Optional.empty();
        }
        Map<String, TransformData> baseTf = new LinkedHashMap<>();
        java.util.Set<String> magicParts = new java.util.HashSet<>();
        for (PartState ps : current.parts()) {
            baseTf.put(ps.partId(), ps.transform());
        }
        for (BlueprintPart bpp : bp.partsById().values()) {
            if (bpp.allowFloating()) {
                magicParts.add(bpp.id());
            }
        }
        com.google.gson.JsonObject clean = com.morrow.glorymod.form.FormAnimSupport.sanitize(
                rawAnim, baseTf, targetRef.formId().toString(), magicParts);
        if (clean == null) {
            return Optional.empty();
        }

        String animPath = targetRef.switchAnimation().orElse("");
        if (!animPath.matches("animations/[^/]+\\.json")) {
            String safe = targetRef.formId().getPath().replaceAll("[^A-Za-z0-9_-]", "_");
            animPath = "animations/switch_" + safe + ".json";
            int n = 1;
            while (isAnimPathUsedByOther(bp, targetRef.formId(), animPath)) {
                animPath = "animations/switch_" + safe + "_" + (n++) + ".json";
            }
        }
        clean.addProperty("id", animPath.substring("animations/".length(), animPath.length() - 5));

        Map<String, com.google.gson.JsonObject> animations = new LinkedHashMap<>(bp.animations());
        animations.put(animPath, clean);
        List<BlueprintFormRef> forms = new ArrayList<>();
        for (BlueprintFormRef r : bp.manifest().forms()) {
            if (r.formId().equals(targetRef.formId())) {
                forms.add(new BlueprintFormRef(r.formId(), r.weaponType(), Optional.of(animPath), r.dual()));
            } else {
                forms.add(r);
            }
        }
        var m = bp.manifest();
        BlueprintManifest nm = new BlueprintManifest(m.formatVersion(), m.id(), m.name(), m.author(),
                m.primaryWeaponType(), List.copyOf(forms), m.slotTemplates(), m.requiredSlots(), m.parts(), m.iconPng(), m.partTemplates(), m.stowed());
        return Optional.of(new Blueprint(nm, bp.parts(), bp.meshes(), animations));
    }

    private static boolean isAnimPathUsedByOther(Blueprint bp, ResourceLocation selfFormId, String animPath) {
        for (BlueprintFormRef other : bp.manifest().forms()) {
            if (!other.formId().equals(selfFormId) && other.switchAnimation().orElse("").equals(animPath)) {
                return true;
            }
        }
        return false;
    }

    private static String uniqueDraftPath(WeaponWorkbenchBlockEntity be, String name) {
        String clean = name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_/-]", "_");
        clean = clean.replaceAll("^[_/]+", "");
        if (clean.isEmpty()) {
            clean = "custom_blueprint";
        }
        if (clean.length() > 48) {
            clean = clean.substring(0, 48);
        }
        return clean;
    }

    // ---- 参数读取 helper（严格类型，非法值给默认后由纯函数范围校验拦截）

    private static String str(JsonObject obj, String key, String fallback) {
        JsonElement e = obj.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : fallback;
    }

    private static Optional<String> optStr(JsonObject obj, String key) {
        String s = str(obj, key, "");
        return s.isEmpty() ? Optional.empty() : Optional.of(s);
    }

    private static float fl(JsonObject obj, String key, float fallback) {
        JsonElement e = obj.get(key);
        if (e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber()) {
            try {
                return e.getAsFloat();
            } catch (NumberFormatException ex) {
                return fallback;
            }
        }
        return fallback;
    }

    private static int integer(JsonObject obj, String key, int fallback) {
        JsonElement e = obj.get(key);
        if (e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber()) {
            try {
                return e.getAsInt();
            } catch (NumberFormatException ex) {
                return fallback;
            }
        }
        return fallback;
    }

    private static boolean bool(JsonObject obj, String key, boolean fallback) {
        JsonElement e = obj.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() ? e.getAsBoolean() : fallback;
    }

    private static float[] optVec3(JsonObject obj, String key) {
        JsonElement e = obj.get(key);
        if (e == null || !e.isJsonArray() || e.getAsJsonArray().size() != 3) {
            return null;
        }
        try {
            JsonArray arr = e.getAsJsonArray();
            return new float[]{arr.get(0).getAsFloat(), arr.get(1).getAsFloat(), arr.get(2).getAsFloat()};
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static ResourceLocation rl(String s) {
        if (s == null || s.isBlank() || s.length() > 128) {
            return null;
        }
        try {
            return ResourceLocation.parse(s.trim());
        } catch (RuntimeException e) {
            return null;
        }
    }
}
