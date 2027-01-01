package com.morrow.glorymod.weapon;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.material.MaterialMining;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.registry.ModDataComponents;
import java.util.List;
import java.util.Map;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;

/** 将武器类型的工具规则、材质挖掘等级/范围与攻击属性统一写入成品武器 ItemStack 组件。 */
public final class WeaponToolComponents {

    private WeaponToolComponents() {
    }

    /** 组装、形态切换、精修提交共用同一入口，保证任何时刻 TOOL / ATTRIBUTE_MODIFIERS / WEAPON_MINING 与当前形态一致。 */
    public static void applyAll(ItemStack stack, WeaponStats stats, List<PartState> parts) {
        if (stack == null || stats == null) {
            return;
        }
        // docs/60 M5：双持生效态下属性修饰符统一加攻速加成（不改变 WEAPON_STATS 本体）
        stats = DualWield.effectiveStats(stack, stats);
        WeaponTypeDef def = GloryData.weaponType(stats.weaponType());
        if (def == null) {
            def = new WeaponTypeDef("", List.of(), Map.of(), stats.abilities(),
                    new WeaponTypeDef.ToolStats(1.0f, 1, "stone"), false, 1.0f);
        }
        MiningProfile profile = MaterialMining.resolveProfile(
                parts, GloryData::material, def, stats.weaponType());
        // 非主形态不享受连锁功能（范围连锁挖掘在非主形态强制关闭，切回主形态后恢复）
        WeaponForms forms = stack.get(ModDataComponents.WEAPON_FORMS.get());
        boolean primaryForm = forms == null
                || com.morrow.glorymod.form.FormRules.isPrimaryIndex(forms.currentIndex());
        profile = MaterialMining.applyFormChainRule(profile, primaryForm);
        double k=com.morrow.glorymod.craft.Care.factor(stack);
        if(k<1){
            stats=com.morrow.glorymod.craft.Care.scaled(stack,stats);
            profile=new MiningProfile(profile.level(),(float)(profile.speed()*k),profile.range(),profile.mineTag(),profile.behavior(),profile.chainMine()&&!com.morrow.glorymod.craft.Care.broken(stack));
        }
        stack.set(DataComponents.TOOL, MaterialMining.buildTool(profile, def));
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, MaterialMining.buildAttributeModifiers(stats));
        stack.set(ModDataComponents.WEAPON_MINING.get(), profile);
    }
}
