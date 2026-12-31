package com.morrow.glorymod.item;

import com.morrow.glorymod.part.RuneTuning;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** 玄砂墨：铭文绘制消耗的墨，按品级（下品~神品）满足不同铭文等级需求。 */
public class RuneInkItem extends Item {
    private final int grade;

    public RuneInkItem(Properties properties, int grade) {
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
        String need = switch (grade) {
            case RuneTuning.GRADE_LOW -> "铭文 1~2 级";
            case RuneTuning.GRADE_COMMON -> "铭文 3 级";
            case RuneTuning.GRADE_REFINED -> "铭文 4 级";
            case RuneTuning.GRADE_SPIRIT -> "铭文 5 级";
            default -> "铭文 6 级及以上";
        };
        tooltip.add(Component.literal("适用：" + need).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("绘制一次铭文消耗 1 个对应品级或更高的玄砂墨")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
