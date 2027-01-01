package com.morrow.glorymod.blueprint;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 蓝图结构校验（不依赖世界/数据包内容，只检查蓝图自身一致性）。
 * 校验项：必需槽位、部件 id 唯一、mesh 引用、fills 体积、transform 数值、端口/连接、形态动画与 commit_form 标记。
 */
public final class BlueprintValidator {

    public enum Severity { ERROR, WARN }

    public record Issue(BlueprintError code, Severity severity, String location, String message) {
    }

    public record Result(boolean ok, List<Issue> issues) {
    }

    private BlueprintValidator() {
    }

    public static Result validate(Blueprint blueprint) {
        List<Issue> issues = new ArrayList<>();
        BlueprintManifest m = blueprint.manifest();

        // 1) 部件 id 唯一性
        Set<String> ids = new HashSet<>();
        for (PartEntry e : blueprint.parts()) {
            if (!ids.add(e.part().id())) {
                issues.add(err(BlueprintError.DUPLICATE_PART_ID, e.path(), "duplicate part id '" + e.part().id() + "'"));
            }
        }

        // 2) 逐部件校验
        for (PartEntry e : blueprint.parts()) {
            validatePart(e, blueprint, m, ids, issues);
        }

        // 3) 必需槽位
        for (String slot : m.requiredSlots()) {
            boolean present = blueprint.parts().stream().anyMatch(e -> slot.equals(e.part().slot()));
            if (!present) {
                issues.add(err(BlueprintError.REQUIRED_SLOT_MISSING, "manifest.requiredSlots",
                        "required slot '" + slot + "' has no part"));
            }
        }

        // 3.5) 形态 0（主形态）必须与 manifest.primaryWeaponType 一致；否则成品会出现“类型=剑、当前形态=斧”的自相矛盾
        List<BlueprintFormRef> forms = m.forms();
        if (!forms.isEmpty() && m.primaryWeaponType() != null) {
            BlueprintFormRef firstForm = forms.get(0);
            if (firstForm.weaponType() != null && !firstForm.weaponType().equals(m.primaryWeaponType())) {
                issues.add(err(BlueprintError.INVALID_FORM, "manifest.forms[" + firstForm.formId() + "]",
                        "first form weaponType '" + firstForm.weaponType()
                                + "' must equal primaryWeaponType '" + m.primaryWeaponType() + "'"));
            }
        }

        // 3.6) 双持形态（docs/60 M5）：左手组非空、真子集、部件存在、锚点属于左手组
        List<String> allPartIds = new ArrayList<>();
        for (PartEntry e : blueprint.parts()) {
            allPartIds.add(e.part().id());
        }
        for (BlueprintFormRef form : m.forms()) {
            if (form.dual().isPresent()) {
                String err = form.dual().get().validate(allPartIds);
                if (err != null) {
                    issues.add(err(BlueprintError.INVALID_DUAL, "manifest.forms[" + form.formId() + "]",
                            "form dual invalid: " + err));
                }
            }
        }

        // 4) 形态与切换动画
        for (BlueprintFormRef form : m.forms()) {
            if (form.switchAnimation().isEmpty()) {
                continue;
            }
            String animPath = form.switchAnimation().get();
            JsonObject anim = blueprint.animations().get(animPath);
            if (anim == null) {
                issues.add(err(BlueprintError.MISSING_REF, "manifest.forms[" + form.formId() + "]",
                        "animation '" + animPath + "' not found in blueprint"));
                continue;
            }
            if (!hasCommitFormMarker(anim)) {
                issues.add(err(BlueprintError.INVALID_ANIMATION_MARKER, animPath,
                        "animation must contain at least one commit_form marker"));
            }
        }

        boolean ok = issues.stream().noneMatch(i -> i.severity() == Severity.ERROR);
        return new Result(ok, List.copyOf(issues));
    }

    private static void validatePart(PartEntry entry, Blueprint blueprint, BlueprintManifest m,
                                     Set<String> allIds, List<Issue> issues) {
        BlueprintPart p = entry.part();
        String loc = entry.path();

        if (p.budgetMb() <= 0) {
            issues.add(err(BlueprintError.INVALID_FILL, loc, "budgetMb must be > 0"));
        }
        // 预算必须覆盖几何体积：否则可用极少材料换取完整模型属性/攻击距离
        if (p.budgetMb() > 0) {
            com.morrow.glorymod.geometry.PartMeshData mesh = BlueprintEdits.partMesh(blueprint, p.id()).orElse(null);
            BlueprintTransform tf = p.transform();
            float sx = tf.scale().x(), sy = tf.scale().y(), sz = tf.scale().z();
            if (mesh != null && finite(sx) && finite(sy) && finite(sz) && sx > 0 && sy > 0 && sz > 0) {
                int minimum = p.allowFloating()
                        ? BlueprintEdits.computeMaxBudgetMb(blueprint, p.id(), mesh, sx, sy, sz)
                        : BlueprintEdits.computeBudgetMb(mesh, sx, sy, sz);
                if (p.budgetMb() < minimum) {
                    issues.add(err(BlueprintError.INVALID_BUDGET, loc,
                            "budgetMb " + p.budgetMb() + " is below geometric volume " + minimum + "mb"));
                }
            }
        }

        // 槽位应在 manifest.slotTemplates 中声明（仅警告，允许模板扩展）
        if (m.slotTemplates() != null && !m.slotTemplates().isEmpty() && !m.slotTemplates().containsKey(p.slot())) {
            issues.add(warn(BlueprintError.MISSING_REF, loc, "slot '" + p.slot() + "' is not declared in manifest.slotTemplates"));
        }

        // mesh 引用
        if (!blueprint.meshes().containsKey(p.mesh())) {
            issues.add(err(BlueprintError.MISSING_REF, loc, "mesh '" + p.mesh() + "' not found in blueprint"));
        }

        // fills
        int sum = 0;
        for (BlueprintFill fill : p.fills()) {
            if (fill.volumeMb() <= 0) {
                issues.add(err(BlueprintError.INVALID_FILL, loc, "fill volumeMb must be > 0"));
            }
            sum += Math.max(0, fill.volumeMb());
            if (fill.group().isPresent() && fill.group().get().isBlank()) {
                issues.add(err(BlueprintError.INVALID_FILL, loc, "fill group must not be blank when present"));
            }
            if (fill.form().isPresent() && fill.form().get().isBlank()) {
                issues.add(err(BlueprintError.INVALID_FILL, loc, "fill form must not be blank when present"));
            }
        }
        if (sum > p.budgetMb()) {
            issues.add(err(BlueprintError.BUDGET_EXCEEDED, loc, "filled " + sum + "mb exceeds budget " + p.budgetMb() + "mb"));
        }

        // transform
        BlueprintTransform t = p.transform();
        if (!finite(t.pos().x()) || !finite(t.pos().y()) || !finite(t.pos().z())
                || !finite(t.scale().x()) || !finite(t.scale().y()) || !finite(t.scale().z())
                || t.scale().x() <= 0 || t.scale().y() <= 0 || t.scale().z() <= 0) {
            issues.add(err(BlueprintError.INVALID_TRANSFORM, loc, "transform contains non-finite values or non-positive scale"));
        }
        if (t.rot().size() != 4) {
            issues.add(err(BlueprintError.INVALID_TRANSFORM, loc, "rot must be a quaternion [x,y,z,w]"));
        } else {
            for (Float f : t.rot()) {
                if (f == null || !finite(f)) {
                    issues.add(err(BlueprintError.INVALID_TRANSFORM, loc, "rot contains non-finite values"));
                    break;
                }
            }
        }

        // 端口表
        Set<String> ownPorts = new HashSet<>();
        for (BlueprintPort port : p.ports()) {
            if (!ownPorts.add(port.id())) {
                issues.add(err(BlueprintError.INVALID_LINK, loc, "duplicate port '" + port.id() + "'"));
            }
        }

        // 连接
        for (BlueprintLink link : p.links()) {
            if (link.to().equals(p.id())) {
                issues.add(err(BlueprintError.INVALID_LINK, loc, "part cannot link to itself"));
                continue;
            }
            if (!allIds.contains(link.to())) {
                issues.add(err(BlueprintError.INVALID_LINK, loc, "link target '" + link.to() + "' does not exist"));
                continue;
            }
            if (!ownPorts.contains(link.port())) {
                issues.add(err(BlueprintError.INVALID_LINK, loc, "link uses unknown local port '" + link.port() + "'"));
            }
            BlueprintPart target = blueprint.partById(link.to()).orElse(null);
            if (target != null) {
                boolean targetHas = target.ports().stream().anyMatch(pt -> pt.id().equals(link.toPort()));
                if (!targetHas) {
                    issues.add(err(BlueprintError.INVALID_LINK, loc,
                            "target '" + link.to() + "' has no port '" + link.toPort() + "'"));
                }
            }
        }
    }

    private static boolean hasCommitFormMarker(JsonObject anim) {
        JsonElement markers = anim.get("markers");
        if (markers == null || !markers.isJsonArray()) {
            return false;
        }
        JsonArray arr = markers.getAsJsonArray();
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject obj = el.getAsJsonObject();
            JsonElement type = obj.get("type");
            JsonElement form = obj.get("formId");
            if (type != null && type.isJsonPrimitive() && "commit_form".equals(type.getAsString())
                    && form != null && form.isJsonPrimitive() && !form.getAsString().isBlank()) {
                return true;
            }
        }
        return false;
    }

    private static boolean finite(float f) {
        return Float.isFinite(f);
    }

    private static Issue err(BlueprintError code, String loc, String msg) {
        return new Issue(code, Severity.ERROR, loc, msg);
    }

    private static Issue warn(BlueprintError code, String loc, String msg) {
        return new Issue(code, Severity.WARN, loc, msg);
    }
}
