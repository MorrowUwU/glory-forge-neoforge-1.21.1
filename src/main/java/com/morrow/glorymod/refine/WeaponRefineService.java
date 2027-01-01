package com.morrow.glorymod.refine;

import com.morrow.glorymod.assembly.AssemblyService;
import com.morrow.glorymod.config.GloryConfig;
import com.morrow.glorymod.material.AttributeResolver;
import com.morrow.glorymod.net.payload.S2CNoticePayload;
import com.morrow.glorymod.part.Finish;
import com.morrow.glorymod.part.GemInlay;
import com.morrow.glorymod.part.RuneTuning;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.polish.PolishState;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.weapon.AssemblyProgress;
import com.morrow.glorymod.weapon.ModularWeaponItem;
import com.morrow.glorymod.weapon.WeaponForms;
import com.morrow.glorymod.weapon.WeaponStats;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 成品武器精修服务端用例（小游戏暂停期间直接完成，无九宫格）：
 *
 * <ul>
 *   <li>只能作用于玩家<b>主手持有的成品银武</b>（有 {@code AssemblyProgress} 与 {@code WeaponStats}），绝不修改工作台蓝图会话；</li>
 *   <li>{@code polish}：对选中部件直接打磨一次（品质取配置 polish.qualityFull，档位“优”，每部件仍限一次）；</li>
 *   <li>{@code socket_gem}：消耗背包 1 个宝石物品镶嵌到选中部件（每部件上限 {@code gemMaxPerPart}）；</li>
 *   <li>{@code remove_gem}：卸下选中部件指定下标宝石并返还 1 个对应物品到背包；</li>
 *   <li>{@code inscribe}：刻写或清除整把武器的铭文文本（显示于 tooltip）。</li>
 * </ul>
 *
 * <p>打磨/宝石加成会同时写回 {@link AssemblyProgress#parts()} 的部件状态并重新结算 {@code partBaseAttributes}，
 * 因此后续按 V 切换形态时打磨与宝石加成也能正确继承，不会被形态切换吞掉。</p>
 */
public final class WeaponRefineService {

    private WeaponRefineService() {
    }

    public static boolean isHoldingFinishedWeapon(ServerPlayer player) {
        ItemStack stack = player.getMainHandItem();
        return stack.getItem() instanceof ModularWeaponItem
                && stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get()) != null
                && stack.get(ModDataComponents.WEAPON_STATS.get()) != null;
    }

    private static void notice(ServerPlayer player, String key, String detail, boolean error) {
        PacketDistributor.sendToPlayer(player, new S2CNoticePayload(key, detail == null ? "" : detail, error));
    }

    /** 内置中文宝石名（避免服务端 en_us 语言环境把物品名翻成英文回显给中文客户端）。 */
    public static String gemLabel(ResourceLocation itemId) {
        return switch (itemId.getPath()) {
            case "diamond" -> "钻石";
            case "emerald" -> "绿宝石";
            case "amethyst_shard" -> "紫水晶碎片";
            case "quartz" -> "石英";
            case "lapis_lazuli" -> "青金石";
            case "echo_shard" -> "回响碎片";
            default -> itemId.getPath();
        };
    }

    public static void apply(ServerPlayer player, String action, String partId, ResourceLocation itemId,
                             int index, String text) {
        if (!isHoldingFinishedWeapon(player)) {
            notice(player, "glory_forge.msg.refine_need_weapon", "", true);
            return;
        }
        switch (action == null ? "" : action) {
            case "polish", "socket_gem", "remove_gem" -> notice(player,"glory_forge.msg.bp_edit_failed","请使用新工艺面板",true);
            case "inscribe" -> inscribe(player, text);
            default -> notice(player, "glory_forge.msg.bp_edit_failed", "refine_action", true);
        }
    }

    // ------------------------------------------------------------------ polish（已迁移至 CraftServer polish 流程，docs/54-A；旧入口在 apply 中拒绝）

    @SuppressWarnings("unused")
    private static void polishPartLegacy(ServerPlayer player, String partId) {
        ItemStack stack = player.getMainHandItem();
        AssemblyProgress progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        PartState target = findPart(progress.parts(), partId);
        if (target == null) {
            notice(player, "glory_forge.msg.polish_no_part", "", true);
            return;
        }
        int total = com.morrow.glorymod.polish.Blemishes.total(target);
        float max = com.morrow.glorymod.craft.Rules.get().polishMax;
        PolishState record = new PolishState(max, max, max, max, 1, total, total, true);
        List<PartState> nextParts = replacePart(progress.parts(), target.partId(), target.withPolish(record));
        if (!commitParts(player, stack, nextParts)) {
            return;
        }
        notice(player, "glory_forge.msg.polish_done", target.partId(), false);
    }

    // ------------------------------------------------------------------ gems

    private static void socketGem(ServerPlayer player, String partId, ResourceLocation itemId) {
        if (itemId == null) {
            notice(player, "glory_forge.msg.gem_invalid", "", true);
            return;
        }
        ItemStack stack = player.getMainHandItem();
        AssemblyProgress progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        PartState target = findPart(progress.parts(), partId);
        if (target == null) {
            notice(player, "glory_forge.msg.polish_no_part", "", true);
            return;
        }
        Map<ResourceLocation, GemCatalog.GemDef> defs =
                GemCatalog.activeDefinitions(GloryConfig.GEM_DEFINITIONS.get());
        GemCatalog.GemDef def = defs.get(itemId);
        if (def == null) {
            notice(player, "glory_forge.msg.gem_invalid", itemId.toString(), true);
            return;
        }
        int maxGems = GloryConfig.GEM_MAX_PER_PART.get();
        if (target.gems().size() >= maxGems) {
            notice(player, "glory_forge.msg.gem_full", maxGems + " 孔/部件", true);
            return;
        }
        Item gemItem = BuiltInRegistries.ITEM.get(itemId);
        if (!player.isCreative() && AssemblyService.countItem(player, gemItem) < 1) {
            notice(player, "glory_forge.msg.not_enough_items", gemLabel(itemId) + " ×1", true);
            return;
        }
        String label = gemLabel(itemId);
        List<GemInlay> newGems = new ArrayList<>(target.gems());
        newGems.add(new GemInlay(itemId, label, def.attributes()));
        List<PartState> nextParts = replacePart(progress.parts(), target.partId(), target.withGems(newGems));
        if (!commitParts(player, stack, nextParts)) {
            return;
        }
        AssemblyService.consumeItem(player, gemItem, 1);
        player.getInventory().setChanged();
        player.inventoryMenu.sendAllDataToRemote();
        notice(player, "glory_forge.msg.gem_socketed", target.partId() + " ← " + label, false);
    }

    private static void removeGem(ServerPlayer player, String partId, int index) {
        ItemStack stack = player.getMainHandItem();
        AssemblyProgress progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        PartState target = findPart(progress.parts(), partId);
        if (target == null || target.gems().isEmpty()) {
            notice(player, "glory_forge.msg.gem_none", "", true);
            return;
        }
        int idx = index < 0 || index >= target.gems().size() ? target.gems().size() - 1 : index;
        GemInlay removed = target.gems().get(idx);
        List<GemInlay> newGems = new ArrayList<>(target.gems());
        newGems.remove(idx);
        List<PartState> nextParts = replacePart(progress.parts(), target.partId(), target.withGems(newGems));
        if (!commitParts(player, stack, nextParts)) {
            return;
        }
        Item gemItem = BuiltInRegistries.ITEM.get(removed.itemId());
        if (gemItem != null && !gemItem.equals(net.minecraft.world.item.Items.AIR)) {
            ItemStack refund = new ItemStack(gemItem, 1);
            if (!player.getInventory().add(refund)) {
                player.drop(refund, false);
            }
        }
        player.getInventory().setChanged();
        player.inventoryMenu.sendAllDataToRemote();
        notice(player, "glory_forge.msg.gem_removed", target.partId() + "：退回 " + removed.label(), false);
    }

    // ------------------------------------------------------------------ inscription

    private static void inscribe(ServerPlayer player, String rawText) {
        String cleaned = cleanInscription(rawText == null ? "" : rawText, GloryConfig.INSCRIPTION_MAX_LENGTH.get());
        ItemStack stack = player.getMainHandItem();
        if (cleaned.isEmpty()) {
            stack.remove(ModDataComponents.WEAPON_INSCRIPTION.get());
            player.getInventory().setChanged();
            player.inventoryMenu.sendAllDataToRemote();
            notice(player, "glory_forge.msg.inscription_cleared", "", false);
            return;
        }
        stack.set(ModDataComponents.WEAPON_INSCRIPTION.get(), cleaned);
        player.getInventory().setChanged();
        player.inventoryMenu.sendAllDataToRemote();
        notice(player, "glory_forge.msg.inscription_done", cleaned, false);
    }

    public static String cleanInscription(String raw, int maxLen) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length() && sb.length() < maxLen; i++) {
            char c = raw.charAt(i);
            if (c == '§') {
                i++; // 连同 § 后的格式码字母一起跳过，避免铭文里残留 "c" / "l" 等字符
                continue;
            }
            if (c >= 32 && c != 127) { // 过滤换行/控制符
                sb.append(c);
            }
        }
        String s = sb.toString().trim();
        return s.length() > maxLen ? s.substring(0, maxLen) : s;
    }

    // ------------------------------------------------------------------ shared commit

    /** 重算武器属性与 partBase 并写入物品组件（保留当前耐久损伤，防止打磨耐久刷修复）。 */
    public static boolean commitParts(ServerPlayer player, ItemStack stack, List<PartState> nextParts) {
        AssemblyProgress progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        WeaponStats stats = stack.get(ModDataComponents.WEAPON_STATS.get());
        WeaponForms forms = stack.get(ModDataComponents.WEAPON_FORMS.get());
        if (progress == null || stats == null) {
            return false;
        }
        ResourceLocation currentType = forms != null && forms.currentForm() != null
                ? forms.currentForm().weaponType() : stats.weaponType();
        double baseEfficiency = com.morrow.glorymod.blueprint.WeaponBaseRules.efficiencyOf(
                stack.get(ModDataComponents.WEAPON_BASE.get()));
        AttributeResolver.Result resolved = AttributeResolver.resolve(
                nextParts, currentType, stats.quality(), baseEfficiency);
        if (!resolved.ok()) {
            notice(player, "glory_forge.msg.invalid_material", "", true);
            return false;
        }
        AssemblyProgress nextProgress = new AssemblyProgress(progress.blueprintId(), progress.weaponType(),
                List.copyOf(nextParts), progress.revision() + 1, progress.partTreeHash());
        // 主形态基础属性始终按主形态（形态 0）武器类型结算，供后续形态切换继承
        ResourceLocation primaryType = forms != null && !forms.forms().isEmpty()
                && forms.forms().get(0).weaponType() != null ? forms.forms().get(0).weaponType() : currentType;
        Map<String, Map<String, Double>> partBase = AttributeResolver.resolvePartBase(
                nextParts, primaryType, stats.quality(), baseEfficiency);
        // 当前形态下按实际模型长度重算攻击距离（保留一位小数）
        Map<String, com.morrow.glorymod.part.TransformData> tfMap = new java.util.LinkedHashMap<>();
        for (PartState p : nextParts) {
            tfMap.put(p.partId(), p.transform());
        }
        com.morrow.glorymod.weapon.DualWield curDual = forms != null && forms.currentForm() != null
                ? forms.currentForm().dual().orElse(null) : null;
        double reach = com.morrow.glorymod.weapon.WeaponReach.computeForStack(stack, nextParts, tfMap, curDual);
        com.morrow.glorymod.weapon.WeaponStats nextStats =
                com.morrow.glorymod.weapon.WeaponReach.withReach(resolved.stats(), reach);

        int oldDamage = stack.getDamageValue();
        int oldMaxDamage = Math.max(1, stack.getMaxDamage());
        stack.set(ModDataComponents.ASSEMBLY_PROGRESS.get(), nextProgress);
        stack.set(ModDataComponents.WEAPON_STATS.get(), nextStats);
        if (forms != null) {
            stack.set(ModDataComponents.WEAPON_FORMS.get(), new WeaponForms(forms.forms(), forms.currentIndex(), partBase));
        }
        int maxDamage = (int) Math.max(1.0, Math.floor(nextStats.attribute("durability", 1.0)));
        stack.set(net.minecraft.core.component.DataComponents.MAX_DAMAGE, maxDamage);
        // 耐久上限变化时按比例折算旧损伤：不会因换低耐久材料直接损坏，也不会把已损坏武器顺带修好
        stack.set(net.minecraft.core.component.DataComponents.DAMAGE,
                com.morrow.glorymod.craft.Care.resizeDamage(oldDamage, oldMaxDamage, maxDamage));
        com.morrow.glorymod.weapon.WeaponToolComponents.applyAll(stack, nextStats, nextParts);
        syncEnchantments(player, stack, nextParts);

        player.getInventory().setChanged();
        player.inventoryMenu.sendAllDataToRemote();
        return true;
    }

    private static PartState findPart(List<PartState> parts, String partId) {
        if (partId == null || partId.isEmpty() || partId.length() > 64) {
            return null;
        }
        for (PartState p : parts) {
            if (p.partId().equals(partId)) {
                return p;
            }
        }
        return null;
    }

    private static List<PartState> replacePart(List<PartState> parts, String partId, PartState replacement) {
        List<PartState> out = new ArrayList<>(parts.size());
        for (PartState p : parts) {
            out.add(p.partId().equals(partId) ? replacement : p);
        }
        return List.copyOf(out);
    }
    /**
     * 按当前部件铭文（含金部件第二槽）与金纹增幅重建物品附魔：
     * 无金部件时等级不超过原版附魔上限；有金部件（extra>0）时上限放宽为「原版上限 + 金纹增幅」，可超过原版上限。
     */
    public static void syncEnchantments(ServerPlayer player, ItemStack stack, List<PartState> parts) {
        stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS,
                net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
        int extra = RuneTuning.extraRuneLevels(parts);
        java.util.Map<String, Integer> levels = new java.util.HashMap<>();
        for (PartState part : parts) {
            Finish f = part.finish();
            for (int slot = 0; slot < 2; slot++) {
                String effect = f.effectAt(slot);
                int base = f.levelAt(slot);
                if (!effect.isEmpty() && base > 0) {
                    levels.merge(effect, base + extra, Math::max);
                }
            }
        }
        levels.forEach((id, lvl) -> {
            ResourceLocation key = ResourceLocation.tryParse(id);
            if (key == null) return;
            player.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                    .getHolder(key).ifPresent(holder -> {
                        int vanillaMax = holder.value().getMaxLevel();
                        int cap = extra > 0 ? vanillaMax + extra : vanillaMax;
                        stack.enchant(holder, Math.min(lvl, cap));
                    });
        });
        stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false);
    }

}
