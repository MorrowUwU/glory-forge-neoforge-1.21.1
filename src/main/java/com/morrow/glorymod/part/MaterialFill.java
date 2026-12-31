package com.morrow.glorymod.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * 部件上已填充的材料：材料 id + 体积（mb）+ 填充形态（block / ingot，可空兼容旧数据）。
 * group 为可选网格材质组（对应 mesh.materials.groups 的 key），
 * 用于“部件按所用材料材质渲染”的绑定；null 表示未指定（渲染取体积最大者兜底）。
 */
public record MaterialFill(ResourceLocation materialId, int volumeMb, String group, String form) {

    /** 兼容旧调用点（未指定填充形态）。 */
    public MaterialFill(ResourceLocation materialId, int volumeMb, String group) {
        this(materialId, volumeMb, group, null);
    }

    // 注意：不要在 RecordCodecBuilder 内把 Optional 的 xmap 结果映射成裸 null（缺失字段会触发 DFU 的 Optional.of(null) NPE）。
    // 正确做法：字段保持 Optional<String>，在 apply 里 orElse(null)。
    public static final Codec<MaterialFill> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("material").forGetter(MaterialFill::materialId),
            Codec.INT.fieldOf("volumeMb").forGetter(MaterialFill::volumeMb),
            Codec.STRING.optionalFieldOf("group").forGetter(fill -> Optional.ofNullable(fill.group())),
            Codec.STRING.optionalFieldOf("form").forGetter(fill -> Optional.ofNullable(fill.form()))
    ).apply(instance, (materialId, volumeMb, group, form) ->
            new MaterialFill(materialId, volumeMb, group.orElse(null), form.orElse(null))));
}
