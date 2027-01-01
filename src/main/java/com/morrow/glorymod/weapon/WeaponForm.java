package com.morrow.glorymod.weapon;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.morrow.glorymod.part.TransformData;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * 武器的一个形态（M6）：绑定一个 weaponType、切换动画 id、以及该形态下各部件的变换。
 *
 * @param weaponType     该形态使用的武器类型（数据包 WeaponTypeDef id；决定属性加成与 ItemAbility 整包）
 * @param animationId    GeckoLib triggerable 动画键（与 AnimationController#triggerableAnim 的 key 一致）
 * @param partTransforms 部件 id → 该形态下的 Transform（相对整机/锚点）；缺省沿用当前部件的 transform
 * @param dual           双持配置（docs/60 M5）；缺省 Optional.empty() 表示单持
 */
public record WeaponForm(ResourceLocation weaponType, String animationId, Map<String, TransformData> partTransforms,
                         Optional<DualWield> dual) {

    public WeaponForm {
        dual = dual == null ? Optional.empty() : dual;
    }

    /** 兼容旧 3 参构造（单持形态）。 */
    public WeaponForm(ResourceLocation weaponType, String animationId, Map<String, TransformData> partTransforms) {
        this(weaponType, animationId, partTransforms, Optional.empty());
    }

    public static final Codec<WeaponForm> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("weaponType").forGetter(WeaponForm::weaponType),
            Codec.STRING.optionalFieldOf("animationId", "switch").forGetter(WeaponForm::animationId),
            Codec.unboundedMap(Codec.STRING, TransformData.CODEC).optionalFieldOf("partTransforms", Map.of())
                    .forGetter(WeaponForm::partTransforms),
            DualWield.CODEC.optionalFieldOf("dual").forGetter(WeaponForm::dual)
    ).apply(instance, WeaponForm::new));
}
