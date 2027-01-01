package com.morrow.glorymod.assembly;

import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.blueprint.BlueprintEdits;
import com.morrow.glorymod.blueprint.BlueprintService;
import com.morrow.glorymod.config.GloryConfig;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.material.AttributeResolver;
import com.morrow.glorymod.material.MaterialCostCalculator;
import com.morrow.glorymod.material.MaterialCostRules;
import com.morrow.glorymod.material.MaterialForms;
import com.morrow.glorymod.material.PartMaterialRules;
import com.morrow.glorymod.net.payload.S2CNoticePayload;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.weapon.ModularWeaponItem;
import com.morrow.glorymod.weapon.WeaponFactory;
import com.morrow.glorymod.workbench.BenchEffects;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import com.morrow.glorymod.workbench.WorkbenchSession;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

/** 设定材料只改计划；仅玩家主动组装时，在服务端主线程一次性验料、扣料、发放成品。 */
public final class AssemblyService {
    private AssemblyService() {}

    private static void fail(ServerPlayer player, WeaponWorkbenchBlockEntity be, String key, String detail) {
        BenchEffects.signal(be, BenchEffects.FAIL);
        PacketDistributor.sendToPlayer(player, new S2CNoticePayload(key, detail, true));
    }

    public static void fillPart(ServerPlayer player, WeaponWorkbenchBlockEntity be, String partId,
                                ResourceLocation materialId, String form) {
        fillPart(player, be, partId, materialId, form, null, 0);
    }

    public static void fillPart(ServerPlayer player, WeaponWorkbenchBlockEntity be, String partId,
                                ResourceLocation materialId, String form, String group) {
        fillPart(player, be, partId, materialId, form, group, 0);
    }

    /** maxUnits 为 0 时填满剩余预算；正数时按指定单位分次填充。 */
    public static void fillPart(ServerPlayer player, WeaponWorkbenchBlockEntity be, String partId,
                                ResourceLocation materialId, String form, String group, int maxUnits) {
        if (player.getMainHandItem().getItem() instanceof ModularWeaponItem) {
            fail(player, be, "glory_forge.msg.refine_shape_locked", "");
            return;
        }
        if (maxUnits < 0 || maxUnits > 64) {
            fail(player, be, "glory_forge.msg.fill_failed", "units");
            return;
        }
        if (group != null) {
            group = group.trim();
            if (group.isEmpty()) {
                group = null;
            } else if (group.length() > 48 || !group.matches("[A-Za-z0-9_.-]+")) {
                fail(player, be, "glory_forge.msg.fill_failed", "group");
                return;
            }
        }
        if (BlueprintService.isDesignTable(be)) {
            fail(player, be, "bench.glory_forge.need_forge", "");
            return;
        }
        WorkbenchSession session = be.session();
        if (!BlueprintService.canEdit(be)) {
            fail(player, be, "glory_forge.msg.busy", "");
            return;
        }
        PartState part = partId == null || partId.isEmpty() || partId.length() > 64 ? null : session.part(partId);
        if (part == null) {
            fail(player, be, "glory_forge.msg.fill_failed", "part");
            return;
        }
        if (form == null || form.isEmpty() || form.length() > 32) {
            fail(player, be, "glory_forge.msg.fill_failed", "form");
            return;
        }
        MaterialDef def = materialId == null ? null : GloryData.material(materialId);
        if (def == null || !PartMaterialRules.allowsMaterial(part, GloryData.partTemplate(part.templateId()), materialId, def)) {
            fail(player, be, "glory_forge.msg.invalid_material", "");
            return;
        }
        MaterialForms.Quote quote = MaterialCostRules.fillQuote(
                def, form, part.budgetMb(), part.remainingMb(), maxUnits).orElse(null);
        if (quote == null) {
            fail(player, be, "glory_forge.msg.fill_failed", "remaining=" + part.remainingMb() + "mb");
            return;
        }
        Item item = BuiltInRegistries.ITEM.get(quote.itemId());
        if (item == null || item == Items.AIR) {
            fail(player, be, "glory_forge.msg.invalid_material", quote.itemId().toString());
            return;
        }
        Optional<WorkbenchSession> next = session.withPartFill(partId, materialId, quote.volumeMb(), group, quote.form());
        if (next.isEmpty()) {
            fail(player, be, "glory_forge.msg.fill_failed", "");
            return;
        }
        WorkbenchSession ns = next.get();
        if (ns.blueprint().isPresent()) {
            var syncedBp = BlueprintEdits.syncBlueprintFromParts(ns.blueprint().get(), ns.parts());
            ns = ns.withBlueprint(syncedBp, ns.parts());
        }
        be.setSession(ns);
        BenchEffects.signal(be, BenchEffects.WORK);
        PacketDistributor.sendToPlayer(player, new S2CNoticePayload("glory_forge.msg.filled",
                materialId.getPath() + " +" + quote.volumeMb() + "mb", false));
    }

    public static int countItem(ServerPlayer player, Item item) {
        int total = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty() && stack.is(item)) total += stack.getCount();
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (!stack.isEmpty() && stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    /** 先主背包、后副手；调用前必须确认 countItem 足够。创造模式不扣材料。 */
    public static void consumeItem(ServerPlayer player, Item item, int units) {
        if (player != null && player.isCreative()) {
            return;
        }
        int left = consumeFrom(player.getInventory().items, item, units);
        consumeFrom(player.getInventory().offhand, item, left);
    }

    private static int consumeFrom(List<ItemStack> stacks, Item item, int left) {
        for (int i = 0; i < stacks.size() && left > 0; i++) {
            ItemStack stack = stacks.get(i);
            if (stack.isEmpty() || !stack.is(item)) continue;
            int take = Math.min(left, stack.getCount());
            stack.shrink(take);
            left -= take;
        }
        return left;
    }

    public static void requestAssembly(ServerPlayer player, WeaponWorkbenchBlockEntity be) {
        com.morrow.glorymod.craft.CraftServer.open(player,be,"forge","","");
    }

    public static void forge(ServerPlayer player, WeaponWorkbenchBlockEntity be,float quality,Map<Item,Integer> supplement,Runnable success) {
        if(!be.workpiece().isEmpty())return;
        if (BlueprintService.isDesignTable(be)) {
            fail(player, be, "bench.glory_forge.need_forge", "");
            return;
        }
        if (player.getMainHandItem().getItem() instanceof ModularWeaponItem) {
            fail(player, be, "glory_forge.msg.refine_need_blueprint_mode", "");
            return;
        }
        long now = player.level().getGameTime();
        WorkbenchSession session = be.clearExpiredPending(now);
        if (be.pendingPolish() != null && be.pendingPolish().expired(now)) be.setPendingPolish(null);
        if (!BlueprintService.canEdit(be)) {
            fail(player, be, "glory_forge.msg.busy", "");
            return;
        }
        if (session.blueprint().isEmpty()) {
            fail(player, be, "bench.glory_forge.need_plan", "");
            return;
        }
        // docs/60 M2（修订二）：剑胚在组装阶段按会话选择；底料作为额外 fills 追加进结算部件，并照常计入材料消耗
        Blueprint forgeBp = session.blueprint().orElse(null);
        var baseDef = com.morrow.glorymod.blueprint.WeaponBaseRules.resolveSelected(session.baseId(), session.weaponType());
        List<PartState> effectiveParts = baseDef == null ? session.parts()
                : com.morrow.glorymod.blueprint.WeaponBaseRules.withBaseFills(session.parts(), baseDef, session.weaponType());
        AssemblyRules.Validation validation = AssemblyRules.validate(
                effectiveParts, mergedRequiredSlots(session),
                GloryConfig.ASSEMBLY_OVERLAP_THRESHOLD.get(), GloryConfig.FORM_FLOATING_TOLERANCE.get());
        if (!validation.ok()) {
            String key = "glory_forge.msg." + validation.errors().getFirst().name().toLowerCase(Locale.ROOT);
            fail(player, be, key, validationDetail(validation.errors()));
            return;
        }
        List<String> matRuleErrors = PartMaterialRules.validatePartsForAssembly(effectiveParts, GloryData::material);
        if (!matRuleErrors.isEmpty()) {
            fail(player, be, "glory_forge.msg.fill_failed", matRuleErrors.getFirst());
            return;
        }
        Map<Item, Integer> needed = new LinkedHashMap<>();
        // 扣料按结算部件（会话自选 fills + 剑胚底料）计算：底料同样消耗材料
        var bill = MaterialCostCalculator.computeStrict(effectiveParts, GloryData::material);
        if (bill.isEmpty()) {
            fail(player, be, "glory_forge.msg.invalid_material", "");
            return;
        }
        if (bill.get().isEmpty() && effectiveParts.stream()
                .anyMatch(p -> p.fills() == null || p.fills().isEmpty() || p.filledMb() <= 0)) {
            fail(player, be, "glory_forge.msg.invalid_material", "");
            return;
        }
        for (var entry : bill.get().entrySet()) {
            Item item = BuiltInRegistries.ITEM.get(entry.getKey());
            if (item == null || item == Items.AIR || entry.getValue() <= 0) {
                fail(player, be, "glory_forge.msg.invalid_material", entry.getKey().toString());
                return;
            }
            needed.put(item, entry.getValue());
        }
        supplement.forEach((item, n) -> needed.merge(item, n, Integer::sum));
        // 一次性列出全部缺口（物品注册名,需要,持有），客户端按本地语言显示；不再只报第一个或仅响提示音
        // 创造模式不校验/不消耗材料（方便测试）
        if (!player.isCreative()) {
            StringBuilder missing = new StringBuilder();
            for (var e : needed.entrySet()) {
                int have = countItem(player, e.getKey());
                if (have < e.getValue()) {
                    if (missing.length() > 0) missing.append(';');
                    missing.append(BuiltInRegistries.ITEM.getKey(e.getKey())).append(',').append(e.getValue())
                            .append(',').append(have);
                }
            }
            if (missing.length() > 0) {
                fail(player, be, "glory_forge.msg.not_enough_items", "missing=" + missing);
                return;
            }
        }
        // 剑胚物品占位（docs/60 M2 修订二）：选用剑胚时生存模式需持有 1 个同名剑胚物品，成功结算时消耗
        ResourceLocation baseItemId = baseDef == null ? null : session.baseId().orElse(null);
        if (baseDef != null && !player.isCreative()
                && com.morrow.glorymod.item.WeaponBaseItem.count(player, baseItemId) < 1) {
            fail(player, be, "glory_forge.msg.missing_base_item", baseDef.displayName());
            return;
        }
        if(quality<0){success.run();return;}
        // docs/54-E 修订（docs/67）：复杂度 → 材料品级门槛只作用于品级不足的那个部件自身完整度上限（只降不升），
        // 不再用单个部件的品级不足去压低整把武器的全局品质；其他部件与锤击品质不受牵连。
        List<PartState> forgeParts = effectiveParts;
        var gradeChecks = com.morrow.glorymod.material.MaterialGradeRules.evaluateAll(forgeBp, forgeParts);
        float gradeFactor = com.morrow.glorymod.material.MaterialGradeRules.minFactor(gradeChecks);
        if (gradeFactor < 1f) {
            forgeParts = com.morrow.glorymod.material.MaterialGradeRules.applyIntegrity(forgeParts, gradeChecks);
        }
        double baseEfficiency = com.morrow.glorymod.blueprint.WeaponBaseRules.efficiencyOf(baseDef);
        AttributeResolver.Result resolved = AttributeResolver.resolve(
                forgeParts, session.weaponType(), quality, baseEfficiency);
        if (!resolved.ok()) {
            fail(player, be, "glory_forge.msg.invalid_material", "");
            return;
        }
        com.morrow.glorymod.blueprint.BlueprintBase baseSnapshot = baseDef == null ? null
                : com.morrow.glorymod.blueprint.WeaponBaseRules.snapshot(session.baseId().orElse(null), baseDef);
        ItemStack weapon = WeaponFactory.create(resolved.stats(), forgeParts, session.blueprintId(),
                session.revision(), session.blueprint(), session.handAnchorPartId(), session.handPoseOffset(),
                baseSnapshot);
        if (weapon.isEmpty()) {
            fail(player, be, "bench.glory_forge.invalid", "");
            return;
        }
        needed.forEach((item, units) -> consumeItem(player, item, units));
        if (baseDef != null) {
            com.morrow.glorymod.item.WeaponBaseItem.consumeOne(player, baseItemId);
        }
        be.setWorkpiece(weapon,player);
        player.getInventory().setChanged();
        player.inventoryMenu.sendAllDataToRemote();
        // 当前是自定义菜单，通过 -2 通道把背包变化直接同步到玩家。
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            player.connection.send(new ClientboundContainerSetSlotPacket(-2, 0, i, player.getInventory().getItem(i).copy()));
        }
        success.run();
        BenchEffects.signal(be, BenchEffects.DONE);
        String penaltyDetail = gradeFactor < 1f
                ? com.morrow.glorymod.material.MaterialGradeRules.penaltyDetail(gradeChecks) : "";
        PacketDistributor.sendToPlayer(player, new S2CNoticePayload("glory_forge.msg.assembled", penaltyDetail,
                gradeFactor < 1f));
    }

    public static List<String> mergedRequiredSlots(WorkbenchSession session) {
        var set = new LinkedHashSet<>(session.requiredSlots());
        var wt = GloryData.weaponType(session.weaponType());
        if (wt != null) set.addAll(wt.effectiveCoreSlots());
        return List.copyOf(set);
    }

    private static String validationDetail(List<AssemblyRules.Error> errors) {
        StringBuilder sb = new StringBuilder();
        for (AssemblyRules.Error e : errors) {
            if (sb.length() > 0) sb.append("、");
            sb.append(switch (e) {
                case NO_PARTS -> "没有部件";
                case REQUIRED_SLOT_MISSING -> "缺少核心/必需槽位部件（树中红名槽位）";
                case DISCONNECTED -> "存在未连通部件（连接图未连通）";
                case FLOATING -> "存在浮空/未与主体接触的部件（黄框标注）";
                case OVERLAP_TOO_HIGH -> "部件重叠超限";
                case MISSING_MATERIAL -> "存在未填充材料的部件";
            });
        }
        return sb.toString();
    }
}
