package com.morrow.glorymod.blueprint;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * 部件的一种材料填充（volumeMb 为毫升级体积）。
 * group 可选：映射到网格的材质组（mesh.materials.groups 的 key）；为空时渲染按体积最大者兜底。
 * form 可选：填充形态（"block" / "ingot"，对应数据包 MaterialDef.volumes/items 的 key）；
 * 明确“该蓝图部件是方块还是锭”，创建/填充时据此从玩家背包消耗对应物品。
 */
public record BlueprintFill(ResourceLocation material, int volumeMb, Optional<String> group, Optional<String> form) {

    /** 兼容旧调用点（未指定形态）。 */
    public BlueprintFill(ResourceLocation material, int volumeMb, Optional<String> group) {
        this(material, volumeMb, group, Optional.empty());
    }

    public static final Codec<BlueprintFill> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("material").forGetter(BlueprintFill::material),
            Codec.INT.fieldOf("volumeMb").forGetter(BlueprintFill::volumeMb),
            Codec.STRING.optionalFieldOf("group").forGetter(BlueprintFill::group),
            Codec.STRING.optionalFieldOf("form").forGetter(BlueprintFill::form)
    ).apply(instance, BlueprintFill::new));
}
