package com.morrow.glorymod.item;

import com.morrow.glorymod.part.RuneTuning;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** 篆铭笔：铭文绘制工具，按品级（下品~神品）区分最大耐久与基础成功率。 */
public class RunePenItem extends Item {
    private final int grade;

    public RunePenItem(Properties properties, int grade) {
        super(properties);
        this.grade = Math.max(0, Math.min(RuneTuning.GRADE_COUNT - 1, grade));
    }

    public int grade() {
        return grade;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("品质：" + RuneTuning.gradeName(grade) + "（" + RuneTuning.gradeTag(grade) + "）")
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("基础成功率 " + Math.round(RuneTuning.PEN_BASE_SUCCESS[grade] * 100) + "%")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("耐久上限 " + RuneTuning.PEN_MAX_DAMAGE[grade] + " · 绘制消耗耐久 = 铭文等级×2（最低 2）")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.literal("笔品低于所需墨品时越级绘制会降低成功率")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
