package com.morrow.glorymod.weapon;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;

/**
 * 成品武器的形态表（DataComponent，持久化 + 网络同步）。
 *
 * @param forms             可用形态列表（形态 0 为成型时的当前形态）
 * @param currentIndex      当前形态下标
 * @param partBaseAttributes 每个部件在成型时结算出的基础属性（含材料/满填/打磨/品质，不含武器类型加成）；
 *                          形态切换时按“部件是否移动”分别继承（见 AttrInheritance / FormSwitcher）
 */
public record WeaponForms(
        List<WeaponForm> forms,
        int currentIndex,
        Map<String, Map<String, Double>> partBaseAttributes
) {

    public static final Codec<WeaponForms> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            WeaponForm.CODEC.listOf().fieldOf("forms").forGetter(WeaponForms::forms),
            Codec.INT.optionalFieldOf("currentIndex", 0).forGetter(WeaponForms::currentIndex),
            Codec.unboundedMap(Codec.STRING, Codec.unboundedMap(Codec.STRING, Codec.DOUBLE))
                    .optionalFieldOf("partBaseAttributes", Map.of()).forGetter(WeaponForms::partBaseAttributes)
    ).apply(instance, WeaponForms::new));

    public WeaponForm currentForm() {
        if (forms.isEmpty()) {
            return null;
        }
        int idx = Math.max(0, Math.min(forms.size() - 1, currentIndex));
        return forms.get(idx);
    }

    public WeaponForms withIndex(int newIndex) {
        return new WeaponForms(forms, newIndex, partBaseAttributes);
    }

    public WeaponForms withPartBase(Map<String, Map<String, Double>> newPartBase) {
        return new WeaponForms(forms, currentIndex, Map.copyOf(newPartBase));
    }

    /**
     * 不可变的原始基础姿态表：取形态 0 保存的各部件变换（成型时写入，切换/精修不会改写 forms 列表），
     * 形态 0 缺该部件时回退到传入部件变换。用于渲染缩放基准与目标姿态兜底，绝不使用会被切换提交覆盖的 {@code p.transform()}。
     */
    public java.util.Map<String, com.morrow.glorymod.part.TransformData> basePartTransforms(
            List<com.morrow.glorymod.part.PartState> parts) {
        java.util.Map<String, com.morrow.glorymod.part.TransformData> base = new java.util.LinkedHashMap<>();
        java.util.Map<String, com.morrow.glorymod.part.TransformData> form0 = forms != null && !forms.isEmpty()
                ? forms.get(0).partTransforms() : java.util.Map.of();
        for (com.morrow.glorymod.part.PartState p : parts) {
            base.put(p.partId(), form0.getOrDefault(p.partId(), p.transform()));
        }
        return base;
    }
}
