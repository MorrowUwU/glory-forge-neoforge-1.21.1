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
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartLink;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.weapon.AssemblyProgress;
import com.morrow.glorymod.weapon.ModularWeaponItem;
import com.morrow.glorymod.weapon.WeaponForm;
import com.morrow.glorymod.weapon.WeaponForms;
import com.morrow.glorymod.weapon.WeaponMeshes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * 武器拓本（docs/60 M1）：把一件成品 3D 武器（战利品橙武/预设样本/玩家成品）的模型与结构转换为空白精修的蓝图。
 *
 * <p>转换只读物品组件（{@code WEAPON_MESHES} / {@code ASSEMBLY_PROGRESS} / {@code WEAPON_FORMS} / {@code WEAPON_ICON}），
 * 不依赖世界与玩家背包。携带内容：内嵌网格 JSON、部件（槽位/模板/预算/材料 fills/变换/链接/配置）、形态与切换动画、
 * 2D 图标；<b>不继承</b>打磨、铭文、宝石、完整度与随机品质（由调用方用 {@link BlueprintEdits#freshPartStatesForImport} 重开）。</p>
 */
public final class WeaponBlueprint {

    private WeaponBlueprint() {
    }

    /** 转换结果：成功时 {@code blueprint != null}，失败时 {@code error} 为错误码（用于本地化提示）。 */
    public record Result(Blueprint blueprint, String error) {
        public boolean ok() {
            return blueprint != null;
        }

        static Result fail(String error) {
            return new Result(null, error);
        }
    }

    /**
     * @param idPath 蓝图 id 的 path 部分（命名空间固定 glory_forge），已由调用方保证唯一且合法
     * @param name   蓝图名称（空则回退为 idPath）
     * @param author 作者名（玩家名）
     */
    public static Result fromWeaponStack(ItemStack stack, String idPath, String name, String author) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof ModularWeaponItem)) {
            return Result.fail("not_weapon");
        }
        WeaponMeshes wm = stack.get(ModDataComponents.WEAPON_MESHES.get());
        AssemblyProgress progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        if (wm == null || wm.meshes().isEmpty()) {
            return Result.fail("no_mesh_data");
        }
        if (progress == null || progress.parts().isEmpty()) {
            return Result.fail("no_parts");
        }
        WeaponForms forms = stack.get(ModDataComponents.WEAPON_FORMS.get());
        String icon = stack.get(ModDataComponents.WEAPON_ICON.get());
        BlueprintStowed stowed = stack.get(ModDataComponents.WEAPON_STOWED.get());
        String hover = stack.getHoverName().getString();
        String displayName = name != null && !name.isBlank() ? name : (hover == null ? "" : hover);
        return fromWeaponData(wm, progress, forms, icon, displayName, idPath, author, stowed);
    }

    /**
     * 纯数据转换入口（不依赖 ItemStack / 数据组件注册表，便于单测与工具复用）。
     *
     * @param forms 可为 null（回退为主形态单形态）
     */
    public static Result fromWeaponData(WeaponMeshes wm, AssemblyProgress progress, WeaponForms forms,
                                        String iconPng, String name, String idPath, String author) {
        return fromWeaponData(wm, progress, forms, iconPng, name, idPath, author, null);
    }

    /** docs/60 M4：带入鞘展示（stowed，可为 null）的拓本转换。 */
    public static Result fromWeaponData(WeaponMeshes wm, AssemblyProgress progress, WeaponForms forms,
                                        String iconPng, String name, String idPath, String author,
                                        BlueprintStowed stowed) {
        if (wm == null || wm.meshes().isEmpty()) {
            return Result.fail("no_mesh_data");
        }
        if (progress == null || progress.parts().isEmpty()) {
            return Result.fail("no_parts");
        }
        List<PartState> parts = progress.parts();
        if (parts.size() > BlueprintEdits.MAX_PARTS) {
            return Result.fail("too_many_parts");
        }

        String cleanPath = sanitizeIdPath(idPath);
        ResourceLocation blueprintId = ResourceLocation.fromNamespaceAndPath("glory_forge", cleanPath);
        String cleanName = name == null || name.isBlank() ? cleanPath : name;
        if (cleanName.length() > 64) {
            cleanName = cleanName.substring(0, 64);
        }
        String cleanAuthor = author == null ? "" : author;

        // ---------------- 1) 网格（按部件收集：PartState.meshId → WEAPON_MESHES 内嵌 JSON） ----------------
        Map<String, JsonObject> meshes = new LinkedHashMap<>();
        Map<String, PartMeshData> meshDataByPath = new LinkedHashMap<>();
        Map<String, String> meshPathByPart = new LinkedHashMap<>();
        Map<String, float[]> sizeByPart = new LinkedHashMap<>();
        Set<String> ids = new LinkedHashSet<>();
        for (PartState ps : parts) {
            String pid = ps.partId();
            if (pid == null || !pid.matches("[A-Za-z0-9_-]{1,64}") || !ids.add(pid)) {
                return Result.fail("invalid_part");
            }
            if (!BlueprintEdits.isValidSlot(ps.slot()) || ps.templateId() == null) {
                return Result.fail("invalid_part");
            }
            String meshPath = normalizeMeshPath(ps.meshId(), pid);
            meshPathByPart.put(pid, meshPath);
            if (!meshDataByPath.containsKey(meshPath)) {
                String raw = wm.meshes().get(ps.meshId());
                if (raw == null) {
                    raw = wm.meshes().get(meshPath);
                }
                if (raw == null) {
                    raw = wm.meshes().get("meshes/" + pid + ".json");
                }
                if (raw == null || raw.isEmpty() || raw.length() > 400_000) {
                    return Result.fail("missing_mesh");
                }
                PartMeshData md = parseMesh(raw);
                if (md == null) {
                    return Result.fail("invalid_mesh");
                }
                meshDataByPath.put(meshPath, md);
                meshes.put(meshPath, MeshJson.toJson(meshName(meshPath), md));
            }
            PartMeshData md = meshDataByPath.get(meshPath);
            float[] size = md.size();
            if (!(size[0] > 0f && size[1] > 0f && size[2] > 0f)) {
                size = sizeFromPartState(ps);
            }
            sizeByPart.put(pid, size);
        }

        // ---------------- 2) 端口表（按模板重建；缺失模板时按连接引用补齐端口）与部件 ----------------
        Map<String, List<BlueprintPort>> portsByPart = new LinkedHashMap<>();
        for (PartState ps : parts) {
            PartTemplateDef tpl = GloryData.partTemplate(ps.templateId());
            portsByPart.put(ps.partId(), new ArrayList<>(BlueprintEdits.defaultPorts(tpl, sizeByPart.get(ps.partId()))));
        }
        // 保留武器上的连接：模板未知（如自定义部件模板）时默认端口不含这些 id，这里按引用补出端口，避免丢连接
        for (PartState ps : parts) {
            if (ps.links() == null) {
                continue;
            }
            for (PartLink l : ps.links()) {
                if (l == null || l.port() == null || l.port().isBlank() || l.port().length() > 32
                        || l.toPort() == null || l.toPort().isBlank() || l.toPort().length() > 32) {
                    continue;
                }
                ensurePort(portsByPart, ps.partId(), l.port());
                if (l.toPart() != null && ids.contains(l.toPart()) && !l.toPart().equals(ps.partId())) {
                    ensurePort(portsByPart, l.toPart(), l.toPort());
                }
            }
        }
        List<PartEntry> entries = new ArrayList<>();
        Map<String, ResourceLocation> slotTemplates = new LinkedHashMap<>();
        for (PartState ps : parts) {
            String pid = ps.partId();
            List<BlueprintPort> ports = List.copyOf(portsByPart.get(pid));
            Set<String> ownPortIds = new HashSet<>();
            for (BlueprintPort port : ports) {
                ownPortIds.add(port.id());
            }
            List<BlueprintLink> links = new ArrayList<>();
            if (ps.links() != null) {
                for (PartLink l : ps.links()) {
                    if (l == null || l.toPart() == null || l.toPart().equals(pid) || !ids.contains(l.toPart())) {
                        continue;
                    }
                    if (!ownPortIds.contains(l.port())) {
                        continue;
                    }
                    List<BlueprintPort> targetPorts = portsByPart.get(l.toPart());
                    String targetPort = l.toPort();
                    boolean targetHas = targetPorts != null && targetPorts.stream().anyMatch(tp -> tp.id().equals(targetPort));
                    if (!targetHas) {
                        continue;
                    }
                    BlueprintLink bl = new BlueprintLink(l.port(), l.toPart(), targetPort);
                    if (!links.contains(bl)) {
                        links.add(bl);
                    }
                }
            }
            List<BlueprintFill> fills = new ArrayList<>();
            if (ps.fills() != null) {
                for (MaterialFill f : ps.fills()) {
                    if (f == null || f.materialId() == null || f.volumeMb() <= 0) {
                        continue;
                    }
                    fills.add(new BlueprintFill(f.materialId(), f.volumeMb(),
                            Optional.ofNullable(f.group()), Optional.ofNullable(f.form())));
                }
            }
            TransformData tf = ps.transform() == null || !TransformData.isValid(ps.transform())
                    ? TransformData.IDENTITY : ps.transform();
            BlueprintPart part = new BlueprintPart(pid, ps.slot(), ps.templateId(), meshPathByPart.get(pid),
                    Math.max(1, ps.budgetMb()), ps.allowFloating(), List.copyOf(fills),
                    BlueprintEdits.toBlueprintTransform(tf), ports, List.copyOf(links), Optional.empty(), ps.config());
            entries.add(new PartEntry("parts/" + pid + ".json", part));
            slotTemplates.putIfAbsent(ps.slot(), ps.templateId());
        }

        // ---------------- 3) 形态与切换动画 ----------------
        List<WeaponForm> formList = forms == null || forms.forms() == null ? List.of() : forms.forms();
        List<WeaponForm> collectedForms = formList;
        ResourceLocation primaryType = !collectedForms.isEmpty() && collectedForms.get(0) != null
                && collectedForms.get(0).weaponType() != null
                ? collectedForms.get(0).weaponType()
                : (progress.weaponType() != null ? progress.weaponType()
                : ResourceLocation.fromNamespaceAndPath("glory_forge", "sword"));
        Map<String, TransformData> baseTransforms = new LinkedHashMap<>();
        for (PartState ps : parts) {
            baseTransforms.put(ps.partId(), ps.transform() == null || !TransformData.isValid(ps.transform())
                    ? TransformData.IDENTITY : ps.transform());
        }
        if (!collectedForms.isEmpty() && collectedForms.get(0) != null && collectedForms.get(0).partTransforms() != null) {
            baseTransforms.putAll(collectedForms.get(0).partTransforms());
        }
        List<BlueprintFormRef> formRefs = new ArrayList<>();
        Map<String, JsonObject> animations = new LinkedHashMap<>();
        if (collectedForms.isEmpty()) {
            formRefs.add(new BlueprintFormRef(primaryType, primaryType, Optional.empty()));
        } else {
            for (int i = 0; i < collectedForms.size(); i++) {
                WeaponForm f = collectedForms.get(i);
                ResourceLocation ftype = f == null || f.weaponType() == null ? primaryType : f.weaponType();
                ResourceLocation formId = ResourceLocation.fromNamespaceAndPath("glory_forge", "form_" + i);
                if (i == 0) {
                    formRefs.add(new BlueprintFormRef(formId, ftype, Optional.empty(),
                            f == null ? Optional.empty() : f.dual()));
                    continue;
                }
                String animPath = "animations/switch_form_" + i + ".json";
                animations.put(animPath, buildSwitchAnim(i, formId, parts, baseTransforms,
                        f == null ? Map.of() : f.partTransforms()));
                formRefs.add(new BlueprintFormRef(formId, ftype, Optional.of(animPath),
                        f == null ? Optional.empty() : f.dual()));
            }
        }

        // ---------------- 4) 清单与自校验 ----------------
        LinkedHashSet<String> required = new LinkedHashSet<>();
        WeaponTypeDef wt = GloryData.weaponType(primaryType);
        if (wt != null) {
            for (String core : wt.effectiveCoreSlots()) {
                if (slotTemplates.containsKey(core)) {
                    required.add(core);
                }
            }
        }
        if (required.isEmpty() && !entries.isEmpty()) {
            required.add(entries.get(0).part().slot());
        }
        List<String> partPaths = new ArrayList<>(entries.size());
        for (PartEntry e : entries) {
            partPaths.add(e.path());
        }
        String icon = iconPng == null ? "" : iconPng;
        BlueprintManifest manifest = new BlueprintManifest(BlueprintMigrations.CURRENT_VERSION, blueprintId,
                cleanName, cleanAuthor, primaryType, List.copyOf(formRefs), slotTemplates, List.copyOf(required),
                partPaths, icon, List.of(), java.util.Optional.ofNullable(stowed));
        Blueprint bp = new Blueprint(manifest, List.copyOf(entries), meshes, animations);

        try {
            String json = BlueprintIO.toJsonString(bp);
            Optional<Blueprint> back = BlueprintIO.fromJsonString(json);
            if (back.isEmpty()) {
                return Result.fail("invalid_blueprint");
            }
            return new Result(back.get(), "");
        } catch (BlueprintException | RuntimeException e) {
            return Result.fail("invalid_blueprint");
        }
    }

    // ------------------------------------------------------------------ 内部工具

    private static void ensurePort(Map<String, List<BlueprintPort>> portsByPart, String partId, String portId) {
        List<BlueprintPort> list = portsByPart.get(partId);
        if (list == null || portId == null || portId.isBlank()) {
            return;
        }
        for (BlueprintPort p : list) {
            if (p.id().equals(portId)) {
                return;
            }
        }
        list.add(new BlueprintPort(portId, portPos(portId, list)));
    }

    private static com.morrow.glorymod.util.Vec3f portPos(String name, List<BlueprintPort> existing) {
        // 仅作编辑器端口显示锚点；无尺寸信息时按已有端口分布给上下端猜测
        float y = 0f;
        float half = 0f;
        for (BlueprintPort p : existing) {
            half = Math.max(half, Math.abs(p.pos().y()));
        }
        if (!existing.isEmpty()) {
            half = Math.max(half, 0.05f);
        }
        if ("base".equals(name) || "bottom".equals(name)) {
            y = -half;
        } else if ("tip".equals(name) || "top".equals(name)) {
            y = half;
        }
        return new com.morrow.glorymod.util.Vec3f(0f, y, 0f);
    }

    private static PartMeshData parseMesh(String raw) {
        try {
            JsonElement el = JsonParser.parseString(raw);
            if (!el.isJsonObject()) {
                return null;
            }
            return MeshJson.fromJson(el.getAsJsonObject()).orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static JsonObject buildSwitchAnim(int index, ResourceLocation formId, List<PartState> parts,
                                              Map<String, TransformData> base, Map<String, TransformData> target) {
        int dur = 14;
        JsonObject anim = new JsonObject();
        anim.addProperty("formatVersion", 1);
        anim.addProperty("id", "switch_form_" + index);
        anim.addProperty("durationTicks", dur);
        JsonArray tracks = new JsonArray();
        for (PartState ps : parts) {
            TransformData from = base.getOrDefault(ps.partId(), TransformData.IDENTITY);
            TransformData to = target != null ? target.get(ps.partId()) : null;
            if (to == null || !TransformData.isValid(to)) {
                to = from;
            }
            JsonObject track = new JsonObject();
            track.addProperty("part", ps.partId());
            JsonArray keys = new JsonArray();
            keys.add(FormAnimSupport.keyObject(0, from));
            keys.add(FormAnimSupport.keyObject(dur, to));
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
        return anim;
    }

    private static String normalizeMeshPath(String meshId, String partId) {
        if (meshId != null && meshId.matches("meshes/[^/]+\\.json") && BlueprintIO.isSafePath(meshId)) {
            return meshId;
        }
        return "meshes/" + partId + ".json";
    }

    private static String meshName(String meshPath) {
        String name = meshPath.substring("meshes/".length(), meshPath.length() - ".json".length());
        return name.isEmpty() ? "mesh" : name;
    }

    private static float[] sizeFromPartState(PartState ps) {
        if (ps.meshSize() != null && ps.meshSize().size() == 3) {
            float[] s = {ps.meshSize().get(0), ps.meshSize().get(1), ps.meshSize().get(2)};
            if (s[0] > 0f && s[1] > 0f && s[2] > 0f) {
                return s;
            }
        }
        PartTemplateDef tpl = GloryData.partTemplate(ps.templateId());
        if (tpl != null && tpl.defaultCubeSize().size() == 3) {
            return new float[]{tpl.defaultCubeSize().get(0), tpl.defaultCubeSize().get(1), tpl.defaultCubeSize().get(2)};
        }
        return new float[]{0.12f, 0.4f, 0.08f};
    }

    /** 把任意名称清洗成合法、较短的蓝图 path 片段。 */
    public static String sanitizeIdPath(String raw) {
        String s = raw == null ? "" : raw.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_]+", "_");
        s = s.replaceAll("^_+|_+$", "");
        if (s.isEmpty()) {
            s = "relic";
        }
        if (s.length() > 40) {
            s = s.substring(0, 40);
        }
        return s;
    }
}
