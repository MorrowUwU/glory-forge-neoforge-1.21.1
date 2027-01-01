package com.morrow.glorymod.registry;

import net.minecraft.network.codec.ByteBufCodecs;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.weapon.AssemblyProgress;
import com.morrow.glorymod.weapon.WeaponForms;
import com.morrow.glorymod.weapon.WeaponStats;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 数据组件注册器。 */
public final class ModDataComponents {
    public static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, GloryForge.MODID);

    /** 半成品/成品部件树（持久化 + 网络同步：JSON Codec 经 ByteBufCodecs 转 StreamCodec）。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<AssemblyProgress>> ASSEMBLY_PROGRESS =
            COMPONENTS.registerComponentType("assembly_progress", builder -> builder
                    .persistent(AssemblyProgress.CODEC)
                    .networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(AssemblyProgress.CODEC)));

    /** 服务端结算结果：属性 + ItemAbility 集合 + 形态 + 品质。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<WeaponStats>> WEAPON_STATS =
            COMPONENTS.registerComponentType("weapon_stats", builder -> builder
                    .persistent(WeaponStats.CODEC)
                    .networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(WeaponStats.CODEC)));

    /** 武器形态表（M6）：可用形态、当前形态下标、各部件基础属性（形态切换继承用）。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<WeaponForms>> WEAPON_FORMS =
            COMPONENTS.registerComponentType("weapon_forms", builder -> builder
                    .persistent(WeaponForms.CODEC)
                    .networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(WeaponForms.CODEC)));

    /** 蓝图多面体网格与材料外观（M8）：成品武器手持/GUI 按真实网格渲染用。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.morrow.glorymod.weapon.WeaponMeshes>> WEAPON_MESHES =
            COMPONENTS.registerComponentType("weapon_meshes", builder -> builder
                    .persistent(com.morrow.glorymod.weapon.WeaponMeshes.CODEC)
                    .networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(com.morrow.glorymod.weapon.WeaponMeshes.CODEC)));

    /** 成品武器铭文（刻铭文）：纯文本展示在 tooltip，可通过成品精修界面刻写或清除。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> WEAPON_INSCRIPTION =
            COMPONENTS.registerComponentType("weapon_inscription", builder -> builder
                    .persistent(com.mojang.serialization.Codec.STRING)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8));

    /** 成品武器工具配置（挖掘等级/速度/范围/行为）：组装与形态切换时刷新，驱动 TOOL 组件与范围连锁挖掘。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.morrow.glorymod.weapon.MiningProfile>> WEAPON_MINING =
            COMPONENTS.registerComponentType("weapon_mining", builder -> builder
                    .persistent(com.morrow.glorymod.weapon.MiningProfile.CODEC)
                    .networkSynchronized(com.morrow.glorymod.weapon.MiningProfile.STREAM_CODEC));

    /**
     * 成品武器自定义 2D 物品图标（来自蓝图制作的图标上传）：Base64 PNG（≤32KB、≤128px），
     * 物品栏/背包等 GUI 上下文直接绘制平面贴图，避免 3D 网格渲染压力。
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> WEAPON_ICON =
            COMPONENTS.registerComponentType("weapon_icon", builder -> builder
                    .persistent(com.mojang.serialization.Codec.STRING)
                    .networkSynchronized(ByteBufCodecs.stringUtf8(48_000)));

    /** 成品来源蓝图名称（docs/54-F：银武自动名与蓝图名并存；空则 tooltip 回退显示蓝图 id）。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> WEAPON_BLUEPRINT_NAME =
            COMPONENTS.registerComponentType("weapon_blueprint_name", builder -> builder
                    .persistent(com.mojang.serialization.Codec.STRING)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8));

    /**
     * 剑胚（基底）快照（docs/60 M2）：精修/形态切换重算属性时带入工艺系数与底料信息；
     * 无剑胚/旧武器的成品无此组件（等价于工艺系数 1.0、无底料）。
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.morrow.glorymod.blueprint.BlueprintBase>> WEAPON_BASE =
            COMPONENTS.registerComponentType("weapon_base", builder -> builder
                    .persistent(com.morrow.glorymod.blueprint.BlueprintBase.CODEC)
                    .networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(com.morrow.glorymod.blueprint.BlueprintBase.CODEC)));

    /** 剑胚物品（weapon_base）携带的剑胚 id（docs/60 M2 修订二）：同物品区分粗胚/良胚/精胚/宝胚等。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> WEAPON_BASE_ID =
            COMPONENTS.registerComponentType("weapon_base_id", builder -> builder
                    .persistent(com.mojang.serialization.Codec.STRING)
                    .networkSynchronized(ByteBufCodecs.STRING_UTF8));

    /** 入鞘展示（docs/60 M4）：成品携带蓝图的入鞘挂点与姿态，供玩家腰间/背后渲染刀鞘武器。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.morrow.glorymod.blueprint.BlueprintStowed>> WEAPON_STOWED =
            COMPONENTS.registerComponentType("weapon_stowed", builder -> builder
                    .persistent(com.morrow.glorymod.blueprint.BlueprintStowed.CODEC)
                    .networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(com.morrow.glorymod.blueprint.BlueprintStowed.CODEC)));

    /** 双持生效态（docs/60 M5）：主手持有 + 当前形态双持 + 副手为空时为 true；用于动态加减双持攻速加成（派生状态）。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> WEAPON_DUAL_ACTIVE =
            COMPONENTS.registerComponentType("weapon_dual_active", builder -> builder
                    .persistent(com.mojang.serialization.Codec.BOOL)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.BOOL));

    /**
     * 打刀拔刀状态（docs/67）：true=出鞘（主手画刀身、腰间挂空鞘），false=入鞘（主手隐藏、腰间挂整把带鞘武器）。
     * 仅核心槽含 sheath 的武器类型（打刀）使用；缺省视为出鞘。
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> WEAPON_DRAWN =
            COMPONENTS.registerComponentType("weapon_drawn", builder -> builder
                    .persistent(com.mojang.serialization.Codec.BOOL)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.BOOL));

    /** 打磨度（0..1）：用武器造成伤害或消耗耐久积累，满 100% 可对已抛光部件进行一次「打磨提升」（docs/54-A2-v3）。 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Float>> POLISH_CHARGE =
            COMPONENTS.registerComponentType("polish_charge", builder -> builder
                    .persistent(com.mojang.serialization.Codec.FLOAT)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.FLOAT));

    private ModDataComponents() {
    }
}
