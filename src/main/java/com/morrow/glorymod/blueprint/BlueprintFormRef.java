package com.morrow.glorymod.blueprint;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.morrow.glorymod.weapon.DualWield;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/** 蓝图声明的形态：绑定武器类型与切换动画（animations 路径）；可选双持配置（docs/60 M5）。 */
public record BlueprintFormRef(
        ResourceLocation formId,
        ResourceLocation weaponType,
        Optional<String> switchAnimation,
        Optional<DualWield> dual
) {
    public BlueprintFormRef {
        switchAnimation = switchAnimation == null ? Optional.empty() : switchAnimation;
        dual = dual == null ? Optional.empty() : dual;
    }

    /** 兼容旧 3 参构造（单持形态）。 */
    public BlueprintFormRef(ResourceLocation formId, ResourceLocation weaponType, Optional<String> switchAnimation) {
        this(formId, weaponType, switchAnimation, Optional.empty());
    }

    public static final Codec<BlueprintFormRef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("formId").forGetter(BlueprintFormRef::formId),
            ResourceLocation.CODEC.fieldOf("weaponType").forGetter(BlueprintFormRef::weaponType),
            Codec.STRING.optionalFieldOf("switchAnimation").forGetter(BlueprintFormRef::switchAnimation),
            DualWield.CODEC.optionalFieldOf("dual").forGetter(BlueprintFormRef::dual)
    ).apply(instance, BlueprintFormRef::new));
}
