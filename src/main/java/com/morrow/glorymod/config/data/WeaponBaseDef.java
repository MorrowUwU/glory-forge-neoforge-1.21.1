package com.morrow.glorymod.config.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * 剑胚（基底）定义：data/&lt;ns&gt;/glory/weapon_bases/&lt;id&gt;.json（docs/60 M2）。
 *
 * <p>越高阶的剑胚：底料 {@code baseFills} 更多（计入属性并照常消耗材料）、
 * 工艺系数 {@code efficiency} 更高（只乘材料派生的攻击/耐久/攻速，不乘武器类型/宝石/模板/铭文）、
 * 额外可填充预算 {@code extraBudgetMb} 更大（能装更多材料）。</p>
 *
 * @param displayName    显示名（如"上等剑胚"）
 * @param tier           品阶 0..N（用于排序与展示）
 * @param weaponType     适用武器类型（需与蓝图 primaryWeaponType 一致）
 * @param efficiency     工艺系数，适用于材料派生属性，运行时夹到 [1.0, 1.15]
 * @param extraBudgetMb  额外材料预算（mb）：底料之外玩家还能额外填充的体积
 * @param baseFills      自带底料（材料 + 体积 + 可选目标槽位；槽位缺省写入主核心槽）
 * @param starterSample  可选：起始几何来自哪个样本蓝图 id（空=默认起始模板形状）
 * @param description    说明（配置/界面展示用）
 */
public record WeaponBaseDef(
        String displayName,
        int tier,
        ResourceLocation weaponType,
        double efficiency,
        int extraBudgetMb,
        List<BaseFill> baseFills,
        String starterSample,
        String description
) {

    /** 自带底料条目；slot 为空时写入主核心槽部件。 */
    public record BaseFill(ResourceLocation material, int volumeMb, Optional<String> slot) {
        public BaseFill(ResourceLocation material, int volumeMb) {
            this(material, volumeMb, Optional.empty());
        }

        public BaseFill {
            slot = slot == null ? Optional.empty() : slot.filter(s -> s != null && !s.isBlank());
        }

        public static final Codec<BaseFill> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("material").forGetter(BaseFill::material),
                Codec.INT.fieldOf("volumeMb").forGetter(BaseFill::volumeMb),
                Codec.STRING.optionalFieldOf("slot").forGetter(BaseFill::slot)
        ).apply(instance, BaseFill::new));
    }

    public WeaponBaseDef {
        displayName = displayName == null ? "" : displayName;
        baseFills = baseFills == null ? List.of() : List.copyOf(baseFills);
        starterSample = starterSample == null ? "" : starterSample.trim();
        description = description == null ? "" : description;
    }

    public static final Codec<WeaponBaseDef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.optionalFieldOf("displayName", "").forGetter(WeaponBaseDef::displayName),
            Codec.INT.optionalFieldOf("tier", 0).forGetter(WeaponBaseDef::tier),
            ResourceLocation.CODEC.fieldOf("weaponType").forGetter(WeaponBaseDef::weaponType),
            Codec.DOUBLE.optionalFieldOf("efficiency", 1.0).forGetter(WeaponBaseDef::efficiency),
            Codec.INT.optionalFieldOf("extraBudgetMb", 0).forGetter(WeaponBaseDef::extraBudgetMb),
            BaseFill.CODEC.listOf().optionalFieldOf("baseFills", List.of()).forGetter(WeaponBaseDef::baseFills),
            Codec.STRING.optionalFieldOf("starterSample", "").forGetter(WeaponBaseDef::starterSample),
            Codec.STRING.optionalFieldOf("description", "").forGetter(WeaponBaseDef::description)
    ).apply(instance, WeaponBaseDef::new));
}
