package com.morrow.glorymod.weapon;

import com.morrow.glorymod.blueprint.BlueprintStowed;
import com.morrow.glorymod.material.SheathRules;
import com.morrow.glorymod.material.SlotRoles;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.registry.ModDataComponents;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * 打刀（刃鞘武器）拔刀/收刀状态（docs/67）：
 *
 * <ul>
 *   <li>只有核心槽位包含 sheath 的武器类型（如打刀）才使用该状态；保留刀鞘的可选武器（旧版 M4 剑）行为不变。</li>
 *   <li>{@code WEAPON_DRAWN=true} 表示出鞘（主手画不含鞘的刀身、腰间挂空鞘）；false 表示入鞘（主手隐藏、
 *       腰间挂整把带鞘武器）。</li>
 *   <li>攻击时服务端自动拔出，玩家可用收刀键（默认 R）主动收刀/拔刀。</li>
 * </ul>
 */
public final class SheathState {

    public static final BlueprintStowed DEFAULT_STOWED =
            new BlueprintStowed(BlueprintStowed.WAIST_LEFT, TransformData.IDENTITY);

    private SheathState() {
    }

    /** 主武器类型：优先形态表第一个形态，其次 WEAPON_STATS.weaponType。 */
    public static ResourceLocation primaryType(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        WeaponForms forms = stack.get(ModDataComponents.WEAPON_FORMS.get());
        if (forms != null && forms.forms() != null && !forms.forms().isEmpty()) {
            WeaponForm first = forms.forms().get(0);
            if (first != null && first.weaponType() != null) {
                return first.weaponType();
            }
        }
        WeaponStats stats = stack.get(ModDataComponents.WEAPON_STATS.get());
        return stats == null ? null : stats.weaponType();
    }

    /** 该物品是否为「刃鞘武器」（打刀）：含刀鞘部件且主武器类型声明 sheath 核心槽。 */
    public static boolean requiresSheath(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        AssemblyProgress progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        if (progress == null || progress.parts().isEmpty()) {
            return false;
        }
        boolean hasSheath = false;
        for (PartState p : progress.parts()) {
            if (SlotRoles.isSheath(p)) {
                hasSheath = true;
                break;
            }
        }
        if (!hasSheath) {
            return false;
        }
        return SheathRules.typeRequiresSheath(primaryType(stack));
    }

    /** 按类型+部件判断（成品生成时组件尚未写入也可用）。 */
    public static boolean requiresSheath(ResourceLocation weaponType, List<PartState> parts) {
        if (!SheathRules.typeRequiresSheath(weaponType) || parts == null) {
            return false;
        }
        for (PartState p : parts) {
            if (SlotRoles.isSheath(p)) {
                return true;
            }
        }
        return false;
    }

    /** 是否处于出鞘状态；非刃鞘武器恒为 true。没有状态组件时默认为出鞘。 */
    public static boolean isDrawn(ItemStack stack) {
        if (!requiresSheath(stack)) {
            return true;
        }
        Boolean stored = stack.get(ModDataComponents.WEAPON_DRAWN.get());
        return stored == null || stored;
    }

    /** 纯函数：给定保存值（可为 null）推导出鞘状态，便于单测。 */
    public static boolean drawnOrDefault(Boolean stored) {
        return stored == null || stored;
    }

    /** 纯函数：主手是否应隐藏武器渲染（刃鞘武器入鞘时整把武器挂腰间，手里不画）。 */
    public static boolean hideInHand(boolean sheathWeapon, boolean drawn) {
        return sheathWeapon && !drawn;
    }

    /** 纯函数：腰间展示模式：FULL=整把带鞘武器（入鞘/背包中），SHEATH_ONLY=仅空鞘（出鞘时）。 */
    public enum StowedMode { NONE, FULL, SHEATH_ONLY }

    public static StowedMode stowedMode(boolean sheathWeapon, boolean drawn, boolean mainHand) {
        if (!sheathWeapon) {
            return mainHand ? StowedMode.NONE : StowedMode.FULL;
        }
        if (!mainHand) {
            return StowedMode.FULL;
        }
        return drawn ? StowedMode.SHEATH_ONLY : StowedMode.FULL;
    }

    public static void setDrawn(ItemStack stack, boolean drawn) {
        if (stack != null && !stack.isEmpty()) {
            stack.set(ModDataComponents.WEAPON_DRAWN.get(), drawn);
        }
    }

    /** 该武器中属于刀鞘的部件 id 集合（鞘本体及沿链继承的子部件）。 */
    public static Set<String> sheathPartIds(ItemStack stack, List<PartState> parts) {
        Set<String> cores = SheathRules.coreSlotsForType(primaryType(stack));
        return SheathRules.sheathPartIds(parts, cores);
    }

    /** 刃鞘武器在蓝图未配置入鞘展示时，默认挂左腰、无额外姿态；非刃鞘武器保留原「无 stowed 不挂腰」规则。 */
    public static BlueprintStowed stowedOrDefault(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        BlueprintStowed st = stack.get(ModDataComponents.WEAPON_STOWED.get());
        if (st != null) {
            return st;
        }
        return requiresSheath(stack) ? DEFAULT_STOWED : null;
    }
}
