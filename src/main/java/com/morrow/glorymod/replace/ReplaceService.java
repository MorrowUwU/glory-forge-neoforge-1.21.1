package com.morrow.glorymod.replace;

import com.morrow.glorymod.assembly.AssemblyRules;
import com.morrow.glorymod.assembly.AssemblyService;
import com.morrow.glorymod.blueprint.BlueprintEdits;
import com.morrow.glorymod.blueprint.BlueprintService;
import com.morrow.glorymod.config.GloryConfig;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.material.AttributeResolver;
import com.morrow.glorymod.material.MaterialCostRules;
import com.morrow.glorymod.material.PartMaterialRules;
import com.morrow.glorymod.net.payload.S2CNoticePayload;
import com.morrow.glorymod.net.payload.S2CReplaceResultPayload;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.workbench.BenchEffects;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

/** 旧换料入口也只修改蓝图材料计划。背包由组装统一结算，不预扣、不返还物品。 */
public final class ReplaceService {
    private ReplaceService() {}

    private static void fail(ServerPlayer player, WeaponWorkbenchBlockEntity be, String key) {
        BenchEffects.signal(be, BenchEffects.FAIL);
        PacketDistributor.sendToPlayer(player, new S2CReplaceResultPayload(false, "", 0f, false, List.of()));
        PacketDistributor.sendToPlayer(player, new S2CNoticePayload(key, "", true));
    }

    public static PartState buildReplacementPart(PartState old, List<MaterialFill> newFills, boolean resetPolish) {
        PartState part = old.withFills(List.copyOf(newFills));
        return resetPolish ? part.withPolish(null) : part;
    }

    /** 仅替换目标部件并返回不可变新列表；找不到目标时原样返回。 */
    public static List<PartState> replacePart(List<PartState> parts, String partId, PartState replacement) {
        List<PartState> next = new ArrayList<>(parts.size());
        boolean replaced = false;
        for (PartState part : parts) {
            if (!replaced && part.partId().equals(partId)) {
                next.add(replacement);
                replaced = true;
            } else {
                next.add(part);
            }
        }
        return List.copyOf(next);
    }

    public static void requestStart(ServerPlayer player, WeaponWorkbenchBlockEntity be,
                                    String partId, ResourceLocation materialId, String form) {
        var session = be.clearExpiredPending(player.level().getGameTime());
        if (BlueprintService.isDesignTable(be) || !BlueprintService.canEdit(player, be) || session.blueprint().isEmpty()) {
            fail(player, be, "glory_forge.msg.bp_edit_failed");
            return;
        }
        PartState old = partId == null || partId.isEmpty() || partId.length() > 64 ? null : session.part(partId);
        if (old == null || form == null || form.isEmpty() || form.length() > 32) {
            fail(player, be, "glory_forge.msg.replace_failed");
            return;
        }
        var def = materialId == null ? null : GloryData.material(materialId);
        if (def == null || !PartMaterialRules.allowsMaterial(old, GloryData.partTemplate(old.templateId()), materialId, def)) {
            fail(player, be, "glory_forge.msg.invalid_material");
            return;
        }
        var quote = MaterialCostRules.quoteForVolume(def, form, old.budgetMb()).orElse(null);
        if (quote == null || BuiltInRegistries.ITEM.get(quote.itemId()) == Items.AIR) {
            fail(player, be, "glory_forge.msg.invalid_material");
            return;
        }
        boolean reset = GloryConfig.REPLACE_RESET_POLISH.get();
        var part = buildReplacementPart(old, List.of(new MaterialFill(materialId, quote.volumeMb(), null, quote.form())), reset);
        var next = session.withReplacedPart(partId, part).orElseThrow();
        var validation = AssemblyRules.validate(next.parts(), AssemblyService.mergedRequiredSlots(next),
                GloryConfig.ASSEMBLY_OVERLAP_THRESHOLD.get(), GloryConfig.FORM_FLOATING_TOLERANCE.get());
        if (!validation.ok()) {
            fail(player, be, "glory_forge.msg." + validation.errors().getFirst().name().toLowerCase(Locale.ROOT));
            return;
        }
        var before = AttributeResolver.resolve(session.parts(), session.weaponType(), 1f);
        var after = AttributeResolver.resolve(next.parts(), session.weaponType(), 1f);
        if (!after.ok()) {
            fail(player, be, "glory_forge.msg.invalid_material");
            return;
        }
        var synced = BlueprintEdits.syncBlueprintFromParts(session.blueprint().get(), next.parts());
        var diffs = ReplaceDiff.diff(before.stats().attributes(), after.stats().attributes());
        be.setSession(next.withBlueprint(synced, next.parts()));
        BenchEffects.signal(be, BenchEffects.WORK);
        PacketDistributor.sendToPlayer(player, new S2CReplaceResultPayload(true, partId, 1f, reset, diffs));
        PacketDistributor.sendToPlayer(player, new S2CNoticePayload("glory_forge.msg.filled", "", false));
    }
}
