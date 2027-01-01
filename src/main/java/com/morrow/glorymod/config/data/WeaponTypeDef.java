package com.morrow.glorymod.config.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;

/**
 * 武器类型定义：data/&lt;ns&gt;/glory/weapon_types/&lt;name&gt;.json
 *
 * <p>slots：该类型使用的槽位模板 id；attributeBonuses：类型加成；abilities：NeoForge 1.21.1 的
 * {@code ItemAbility} name 列表（如 sword_dig / axe_dig / axe_strip / pickaxe_dig / hoe_till / shovel_flatten）；
 * durabilityMultiplier：整把武器耐久乘数（默认 1.0）。</p>
 */
public record WeaponTypeDef(
        String displayName,
        List<String> slots,
        Map<String, Double> attributeBonuses,
        List<String> abilities,
        ToolStats tool,
        boolean canFellTree,
        float durabilityMultiplier,
        Mechanics mechanics,
        List<String> coreSlots
) {

    /** 兼容未声明 coreSlots 的 8 参数构造器。 */
    public WeaponTypeDef(String displayName, List<String> slots, Map<String, Double> attributeBonuses,
                         List<String> abilities, ToolStats tool, boolean canFellTree, float durabilityMultiplier, Mechanics mechanics) {
        this(displayName, slots, attributeBonuses, abilities, tool, canFellTree, durabilityMultiplier, mechanics, List.of());
    }

    /** 兼容未声明 mechanics 的 7 参数构造器。 */
    public WeaponTypeDef(String displayName, List<String> slots, Map<String, Double> attributeBonuses,
                         List<String> abilities, ToolStats tool, boolean canFellTree, float durabilityMultiplier) {
        this(displayName, slots, attributeBonuses, abilities, tool, canFellTree, durabilityMultiplier, Mechanics.DEFAULT, List.of());
    }

    public WeaponTypeDef {
        mechanics = mechanics == null ? Mechanics.DEFAULT : mechanics;
        coreSlots = coreSlots == null ? List.of() : List.copyOf(coreSlots);
    }

    /** 实际可用槽位：配置 slots 并保证包含 grip（所有武器类型都要求有握柄部件）。 */
    public List<String> effectiveSlots() {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        if (slots != null) {
            for (String s : slots) {
                if (s != null && !s.isBlank()) {
                    out.add(s);
                }
            }
        }
        if (out.isEmpty()) {
            out.add("blade");
        }
        out.add("grip");
        return List.copyOf(out);
    }

    /**
     * 主核心槽位（核心槽位中只允许一个部件的那个）：显式 coreSlots 的第一个合法槽位；未配置时取 slots 第一个槽位。
     * 注意核心槽位还包含握柄 grip（见 {@link #effectiveCoreSlots()}），grip 始终作为浮空检测基准与核心部件。
     */
    public String effectiveCoreSlot() {
        if (coreSlots != null) {
            for (String s : coreSlots) {
                if (s != null && !s.isBlank()) {
                    return s;
                }
            }
        }
        List<String> slots = effectiveSlots();
        return slots.isEmpty() ? "blade" : slots.get(0);
    }

    /**
     * 全部核心槽位：显式声明的全部核心槽位（主核心槽位在前，另可包含额外核心槽如重锤的 mace_core）+ 握柄 grip。
     * 每个核心槽位只允许一个部件（见 {@code BlueprintEdits.isCoreSlotConflict}）；核心槽位上的部件享受 1.2 倍材料属性加成，
     * 核心部件的多个子部件使用其它槽位，不享受核心加成。grip 同时作为浮空检测基准与默认手持锚点。
     */
    public List<String> effectiveCoreSlots() {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        if (coreSlots != null) {
            for (String s : coreSlots) {
                if (s != null && !s.isBlank()) {
                    out.add(s);
                }
            }
        }
        out.add(effectiveCoreSlot());
        out.add("grip");
        return List.copyOf(out);
    }

    /**
     * 是否为「刃鞘武器」（docs/67）：核心槽位声明包含 sheath（如打刀），刀鞘为必需且唯一的核心部件。
     * 只有这类武器类型才允许拥有刀鞘槽位/刀鞘部件。
     */
    public boolean requiresSheath() {
        return effectiveCoreSlots().contains(com.morrow.glorymod.material.SlotRoles.SHEATH_SLOT);
    }

    /**
     * 原版机制绑定：behavior=行为键（bow/crossbow/trident/mace/pickaxe/shovel/hoe/shears/sword/axe，空则按 weaponType 文件名）；
     * mineTag=挖掘方块 tag id（空则按行为默认）；chainMine=是否按主导材料 mining.range 做范围连锁挖掘；
     * useAnim=蓄力动画（bow/crossbow/spear/none，空则按行为默认）。
     */
    public record Mechanics(String behavior, String mineTag, boolean chainMine, String useAnim) {
        public static final Mechanics DEFAULT = new Mechanics("", "", false, "");

        public Mechanics {
            behavior = behavior == null ? "" : behavior;
            mineTag = mineTag == null ? "" : mineTag;
            useAnim = useAnim == null ? "" : useAnim;
        }

        public static final Codec<Mechanics> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.optionalFieldOf("behavior", "").forGetter(Mechanics::behavior),
                Codec.STRING.optionalFieldOf("mineTag", "").forGetter(Mechanics::mineTag),
                Codec.BOOL.optionalFieldOf("chainMine", false).forGetter(Mechanics::chainMine),
                Codec.STRING.optionalFieldOf("useAnim", "").forGetter(Mechanics::useAnim)
        ).apply(instance, Mechanics::new));
    }

    public record ToolStats(float miningSpeed, int damagePerBlock, String level) {
        public static final Codec<ToolStats> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.FLOAT.optionalFieldOf("miningSpeed", 1.0f).forGetter(ToolStats::miningSpeed),
                Codec.INT.optionalFieldOf("damagePerBlock", 1).forGetter(ToolStats::damagePerBlock),
                Codec.STRING.optionalFieldOf("level", "stone").forGetter(ToolStats::level)
        ).apply(instance, ToolStats::new));
    }

    public static final Codec<WeaponTypeDef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.optionalFieldOf("displayName", "").forGetter(WeaponTypeDef::displayName),
            Codec.STRING.listOf().optionalFieldOf("slots", List.of()).forGetter(WeaponTypeDef::slots),
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("attributeBonuses", Map.of()).forGetter(WeaponTypeDef::attributeBonuses),
            Codec.STRING.listOf().optionalFieldOf("abilities", List.of()).forGetter(WeaponTypeDef::abilities),
            ToolStats.CODEC.optionalFieldOf("tool", new ToolStats(1.0f, 1, "stone")).forGetter(WeaponTypeDef::tool),
            Codec.BOOL.optionalFieldOf("canFellTree", false).forGetter(WeaponTypeDef::canFellTree),
            Codec.FLOAT.optionalFieldOf("durabilityMultiplier", 1.0f).forGetter(WeaponTypeDef::durabilityMultiplier),
            Mechanics.CODEC.optionalFieldOf("mechanics", Mechanics.DEFAULT).forGetter(WeaponTypeDef::mechanics),
            Codec.STRING.listOf().optionalFieldOf("coreSlots", List.of()).forGetter(WeaponTypeDef::coreSlots)
    ).apply(instance, WeaponTypeDef::new));
}
