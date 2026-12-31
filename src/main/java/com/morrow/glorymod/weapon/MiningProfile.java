package com.morrow.glorymod.weapon;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.codec.ByteBufCodecs;

/**
 * 成品武器的工具/挖掘配置文件（写入 DataComponent，随武器物品同步到客户端）：
 *
 * @param level      挖掘等级键（wood/stone/copper/iron/diamond/netherite/gold），由主导材料或类型兜底决定
 * @param speed      对 mineTag 方块的基础挖掘速度（由材料 mining.speed 或对应 Tier 默认速度决定）
 * @param range      范围连锁挖掘边长（奇数 1/3/5；1 表示仅连锁本类型，3 表示如铁 3×3 挖掘范围）
 * @param mineTag    挖掘目标方块 tag id（如 minecraft:mineable/pickaxe）
 * @param behavior   原版武器行为键（bow/crossbow/trident/mace/pickaxe/shovel/hoe/shears/sword/axe）
 * @param chainMine  是否启用按材质 range 的范围连锁挖掘（镐/铲/锄/剪默认 true，可在 weapon_types JSON 配置）
 */
public record MiningProfile(
        String level,
        float speed,
        int range,
        String mineTag,
        String behavior,
        boolean chainMine
) {

    public static final Codec<MiningProfile> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.optionalFieldOf("level", "stone").forGetter(MiningProfile::level),
            Codec.FLOAT.optionalFieldOf("speed", 4.0f).forGetter(MiningProfile::speed),
            Codec.INT.optionalFieldOf("range", 1).forGetter(MiningProfile::range),
            Codec.STRING.optionalFieldOf("mineTag", "").forGetter(MiningProfile::mineTag),
            Codec.STRING.optionalFieldOf("behavior", "sword").forGetter(MiningProfile::behavior),
            Codec.BOOL.optionalFieldOf("chainMine", false).forGetter(MiningProfile::chainMine)
    ).apply(instance, MiningProfile::new));

    /** 返回仅修改 chainMine 的新配置（非主形态禁用连锁时使用）。 */
    public MiningProfile withChainMine(boolean chain) {
        return new MiningProfile(level, speed, range, mineTag, behavior, chain);
    }

    /** 网络同步复用 ByteBufCodecs 的编解码适配（与 ModDataComponents 其他组件一致）。 */
    public static final net.minecraft.network.codec.StreamCodec<
            net.minecraft.network.RegistryFriendlyByteBuf, MiningProfile> STREAM_CODEC =
            ByteBufCodecs.fromCodecWithRegistries(CODEC);
}
