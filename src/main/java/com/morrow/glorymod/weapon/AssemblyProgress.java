package com.morrow.glorymod.weapon;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.PartTreeHash;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * 半成品/成品的组装进度（物品 DataComponent）。会话与物品用 blueprintId + 部件树哈希关联。
 *
 * @param partTreeHash 成型时部件树的 {@link PartTreeHash}（形态切换保持该值不变，作为蓝图来源标识）
 */
public record AssemblyProgress(
        Optional<ResourceLocation> blueprintId,
        ResourceLocation weaponType,
        List<PartState> parts,
        int revision,
        long partTreeHash
) {

    /** 兼容 4 参数构造器：自动按当前部件列表计算 partTreeHash。 */
    public AssemblyProgress(Optional<ResourceLocation> blueprintId, ResourceLocation weaponType,
                            List<PartState> parts, int revision) {
        this(blueprintId, weaponType, parts, revision, PartTreeHash.of(parts));
    }

    public AssemblyProgress {
        parts = List.copyOf(parts);
        if (partTreeHash == 0L && !parts.isEmpty()) {
            partTreeHash = PartTreeHash.of(parts);
        }
    }

    public static final Codec<AssemblyProgress> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.optionalFieldOf("blueprintId").forGetter(AssemblyProgress::blueprintId),
            ResourceLocation.CODEC.optionalFieldOf("weaponType", ResourceLocation.fromNamespaceAndPath("glory_forge", "sword"))
                    .forGetter(AssemblyProgress::weaponType),
            PartState.CODEC.listOf().optionalFieldOf("parts", List.of()).forGetter(AssemblyProgress::parts),
            Codec.INT.optionalFieldOf("revision", 0).forGetter(AssemblyProgress::revision),
            Codec.LONG.optionalFieldOf("partTreeHash", 0L).forGetter(AssemblyProgress::partTreeHash)
    ).apply(instance, AssemblyProgress::new));
}
