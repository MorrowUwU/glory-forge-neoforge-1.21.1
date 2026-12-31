package com.morrow.glorymod.blueprint;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/** 蓝图声明的形态：绑定武器类型与切换动画（animations 路径）。 */
public record BlueprintFormRef(
        ResourceLocation formId,
        ResourceLocation weaponType,
        Optional<String> switchAnimation
) {
    public static final Codec<BlueprintFormRef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("formId").forGetter(BlueprintFormRef::formId),
            ResourceLocation.CODEC.fieldOf("weaponType").forGetter(BlueprintFormRef::weaponType),
            Codec.STRING.optionalFieldOf("switchAnimation").forGetter(BlueprintFormRef::switchAnimation)
    ).apply(instance, BlueprintFormRef::new));
}
