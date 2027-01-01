package com.morrow.glorymod.blueprint;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;

/**
 * 剑胚（基底）快照（docs/60 M2）：锻造时写入成品组件 WEAPON_BASE（id/名称/工艺系数/底料），
 * 数据包改版或删除剑胚定义不会影响旧蓝图与旧成品。
 *
 * @param id         剑胚 id（glory/bases 路径；仅作展示/追溯，运行时数值以本快照为准）
 * @param name       剑胚显示名
 * @param efficiency 工艺系数（材料派生属性乘数，运行时夹到 [1.0, 1.15]）
 * @param baseFills  底料（按材料 + 体积；已计入成品部件 fills 并消耗对应材料）
 */
public record BlueprintBase(String id, String name, double efficiency, List<BlueprintFill> baseFills) {

    public BlueprintBase(String id, String name, double efficiency) {
        this(id, name, efficiency, List.of());
    }

    public BlueprintBase {
        id = id == null ? "" : id;
        name = name == null ? "" : name;
        baseFills = baseFills == null ? List.of() : List.copyOf(baseFills);
    }

    public static final Codec<BlueprintBase> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.optionalFieldOf("id", "").forGetter(BlueprintBase::id),
            Codec.STRING.optionalFieldOf("name", "").forGetter(BlueprintBase::name),
            Codec.DOUBLE.optionalFieldOf("efficiency", 1.0).forGetter(BlueprintBase::efficiency),
            BlueprintFill.CODEC.listOf().optionalFieldOf("baseFills", List.of()).forGetter(BlueprintBase::baseFills)
    ).apply(instance, BlueprintBase::new));

    /** 兼容辅助：用于 manifest Optional 字段的空值判断。 */
    public static Optional<BlueprintBase> none() {
        return Optional.empty();
    }
}
