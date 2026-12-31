package com.morrow.glorymod.client;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.blueprint.BlueprintIO;
import com.morrow.glorymod.blueprint.BlueprintValidator;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.registry.ModItems;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * docs/54-F：纸本图纸（weapon_blueprint 物品 + GloryPlan 数据）的 tooltip 补充
 * 作者 / 武器类型 / 形态数 / 部件数 / 校验摘要，不改变物品数据本身（打印时 JSON 已含全部信息）。
 */
@EventBusSubscriber(modid = GloryForge.MODID, value = Dist.CLIENT)
public final class BlueprintTooltipEvents {

    private static String cachedKey = "";
    private static List<Component> cachedLines = List.of();

    private BlueprintTooltipEvents() {
    }

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack == null || stack.isEmpty() || !stack.is(ModItems.WEAPON_BLUEPRINT.get())) {
            return;
        }
        byte[] bytes = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getByteArray("GloryPlan");
        if (bytes == null || bytes.length == 0) {
            return;
        }
        String key = Integer.toHexString(Arrays.hashCode(bytes)) + ":" + bytes.length;
        if (!key.equals(cachedKey)) {
            cachedKey = key;
            cachedLines = buildLines(bytes);
        }
        if (!cachedLines.isEmpty()) {
            event.getToolTip().addAll(cachedLines);
        }
    }

    private static List<Component> buildLines(byte[] bytes) {
        try {
            Blueprint bp = BlueprintIO.fromJsonString(new String(bytes, StandardCharsets.UTF_8)).orElse(null);
            if (bp == null) {
                return List.of();
            }
            var m = bp.manifest();
            List<Component> lines = new ArrayList<>();
            String author = m.author() == null ? "" : m.author().trim();
            if (author.isEmpty() || "player".equalsIgnoreCase(author)) {
                author = Component.translatable("tooltip.glory_forge.plan_author_unknown").getString();
            }
            lines.add(Component.translatable("tooltip.glory_forge.plan_author", author).withStyle(ChatFormatting.GRAY));
            String typeKey = "weapon_type." + m.primaryWeaponType().getNamespace() + "." + m.primaryWeaponType().getPath();
            String typeFallback = GloryData.weaponType(m.primaryWeaponType()) != null
                    ? GloryData.weaponType(m.primaryWeaponType()).displayName() : m.primaryWeaponType().getPath();
            lines.add(Component.translatable("tooltip.glory_forge.plan_stats",
                    Math.max(1, m.forms().size()), Math.max(0, bp.parts().size()),
                    Component.translatableWithFallback(typeKey, typeFallback)).withStyle(ChatFormatting.GRAY));
            BlueprintValidator.Result r = BlueprintValidator.validate(bp);
            long errs = r.issues().stream().filter(i -> i.severity() == BlueprintValidator.Severity.ERROR).count();
            long warns = r.issues().size() - errs;
            if (errs == 0 && warns == 0) {
                lines.add(Component.translatable("tooltip.glory_forge.plan_ok").withStyle(ChatFormatting.GREEN));
            } else {
                lines.add(Component.translatable("tooltip.glory_forge.plan_issues", errs, warns)
                        .withStyle(errs > 0 ? ChatFormatting.RED : ChatFormatting.YELLOW));
            }
            return List.copyOf(lines);
        } catch (RuntimeException ex) {
            return List.of();
        }
    }
}
