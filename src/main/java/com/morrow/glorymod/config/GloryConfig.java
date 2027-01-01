package com.morrow.glorymod.config;

import java.util.List;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * 服务端 TOML 配置（config/glory_forge-server.toml）。
 *
 * <p>只放“规则数值”；材料体积/属性、武器类型槽位/加成、部件模板等内容在数据包 JSON。</p>
 */
public final class GloryConfig {

    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();

    // [assembly]
    public static final ModConfigSpec.DoubleValue ASSEMBLY_OVERLAP_THRESHOLD;
    public static final ModConfigSpec.IntValue MAZE_BASE_COLS;
    public static final ModConfigSpec.IntValue MAZE_BASE_ROWS;
    public static final ModConfigSpec.IntValue MAZE_FACES_PER_LEVEL;
    public static final ModConfigSpec.IntValue MAZE_MAX_COLS;
    public static final ModConfigSpec.IntValue MAZE_MAX_ROWS;
    public static final ModConfigSpec.DoubleValue MAZE_WALL_DENSITY;
    public static final ModConfigSpec.IntValue MAZE_MAX_STEPS;
    public static final ModConfigSpec.DoubleValue ASSEMBLY_COLLISION_PENALTY;
    public static final ModConfigSpec.DoubleValue ASSEMBLY_QUALITY_FLOOR;

    // [polish]
    public static final ModConfigSpec.DoubleValue POLISH_QUALITY_FULL;
    public static final ModConfigSpec.DoubleValue POLISH_QUALITY_GOOD;
    public static final ModConfigSpec.DoubleValue POLISH_QUALITY_POOR;
    public static final ModConfigSpec.IntValue POLISH_FULL_THRESHOLD_MS;
    public static final ModConfigSpec.IntValue POLISH_GOOD_THRESHOLD_MS;
    public static final ModConfigSpec.BooleanValue POLISH_GLOSS;

    // [render]
    public static final ModConfigSpec.BooleanValue SHEATH_ON_BODY;

    // [dbe] 星火引擎（DBE）动作软兼容（docs/67）：拔刀/收刀/攻击动作 id 对应 DBE 里制作的动作
    public static final ModConfigSpec.BooleanValue DBE_ENABLED;
    public static final ModConfigSpec.ConfigValue<String> DBE_PACK_ID;
    public static final ModConfigSpec.ConfigValue<String> DBE_SLOT_ID;
    public static final ModConfigSpec.ConfigValue<String> DBE_DRAW_ACTION;
    public static final ModConfigSpec.ConfigValue<String> DBE_SHEATHE_ACTION;
    public static final ModConfigSpec.ConfigValue<String> DBE_ATTACK_ACTION;

    // [form]
    public static final ModConfigSpec.DoubleValue FORM_STATIC_INHERIT;
    public static final ModConfigSpec.DoubleValue FORM_MOVED_INHERIT;
    public static final ModConfigSpec.DoubleValue FORM_MOVED_EPSILON;
    public static final ModConfigSpec.BooleanValue FORM_LOCK_DURING_ANIMATION;
    public static final ModConfigSpec.BooleanValue FORM_CHECK_FLOATING_ENDPOINTS_ONLY;
    public static final ModConfigSpec.DoubleValue FORM_FLOATING_TOLERANCE;
    public static final ModConfigSpec.DoubleValue FORM_NON_PRIMARY_BONUS_MIN;
    public static final ModConfigSpec.DoubleValue FORM_NON_PRIMARY_BONUS_MAX;
    public static final ModConfigSpec.DoubleValue FORM_SPEED_PENALTY_REDUCTION_MIN;
    public static final ModConfigSpec.DoubleValue FORM_SPEED_PENALTY_REDUCTION_MAX;
    public static final ModConfigSpec.DoubleValue FORM_DUAL_SPEED_BONUS;
    public static final ModConfigSpec.DoubleValue FORM_DUAL_SECOND_STRIKE;

    // [replace]
    public static final ModConfigSpec.BooleanValue REPLACE_RESET_POLISH;
    public static final ModConfigSpec.BooleanValue REPLACE_RETURN_OLD_MATERIAL;

    // [tool]
    public static final ModConfigSpec.IntValue TOOL_FELL_TREE_MAX_BLOCKS;
    public static final ModConfigSpec.IntValue TOOL_AREA_MAX_BLOCKS;

    // [minigames]
    public static final ModConfigSpec.BooleanValue MINIGAMES_ENABLED;

    // [refine]
    public static final ModConfigSpec.IntValue GEM_MAX_PER_PART;
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> GEM_DEFINITIONS;
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> GEM_STYLES;
    public static final ModConfigSpec.IntValue INSCRIPTION_MAX_LENGTH;

    // [network]
    public static final ModConfigSpec.IntValue NETWORK_MAX_REQUESTS_PER_SECOND;
    public static final ModConfigSpec.IntValue NETWORK_MAX_BLUEPRINT_BYTES;

    // [budget]
    public static final ModConfigSpec.IntValue BUDGET_DEFAULT_MB;
    public static final ModConfigSpec.IntValue BUDGET_ALT_MB;

    // [material_cost] 按材料标签统一配置消耗规则（每部件内该材料累计体积向上取整）
    public static final ModConfigSpec.IntValue MATERIAL_COST_METAL_THRESHOLD_MB;
    public static final ModConfigSpec.IntValue MATERIAL_COST_METAL_INGOT_MB;
    public static final ModConfigSpec.IntValue MATERIAL_COST_METAL_BLOCK_MB;
    public static final ModConfigSpec.IntValue MATERIAL_COST_WOOD_UNIT_MB;
    public static final ModConfigSpec.IntValue MATERIAL_COST_OTHER_UNIT_MB;
    public static final ModConfigSpec.IntValue MATERIAL_COST_MAGIC_UNIT_MB;

    // [stats] 数值体系（全部可通过配置文件调整）
    public static final ModConfigSpec.DoubleValue STAT_BASE_ATTACK;
    public static final ModConfigSpec.DoubleValue STAT_BASE_ATTACK_SPEED;
    public static final ModConfigSpec.DoubleValue STAT_MIN_ATTACK_SPEED;
    public static final ModConfigSpec.DoubleValue STAT_CORE_ATTRIBUTE_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue STAT_GAUSSIAN_SIGMA_RATIO;
    public static final ModConfigSpec.DoubleValue STAT_WEIGHT_SCALE;
    public static final ModConfigSpec.DoubleValue STAT_WEIGHT_FREE_KG;
    public static final ModConfigSpec.DoubleValue STAT_WEIGHT_SPEED_PENALTY_PER_KG;
    public static final ModConfigSpec.DoubleValue STAT_ENTITY_INTERACTION_RANGE_BASE;
    public static final ModConfigSpec.DoubleValue STAT_REACH_REFERENCE_LENGTH;

    public static final ModConfigSpec SPEC;

    static {
        B.push("assembly");
        ASSEMBLY_OVERLAP_THRESHOLD = B.comment("Allowed overlap ratio between connected parts").defineInRange("overlapThreshold", 0.15, 0.0, 1.0);
        MAZE_BASE_COLS = B.defineInRange("mazeBaseCols", 7, 3, 129);
        MAZE_BASE_ROWS = B.defineInRange("mazeBaseRows", 7, 3, 129);
        MAZE_FACES_PER_LEVEL = B.comment("Each N faces add one maze level (复杂度随面数提升)").defineInRange("mazeFacesPerLevel", 4, 1, 64);
        MAZE_MAX_COLS = B.defineInRange("mazeMaxCols", 33, 3, 129);
        MAZE_MAX_ROWS = B.defineInRange("mazeMaxRows", 33, 3, 129);
        MAZE_WALL_DENSITY = B.defineInRange("mazeWallDensity", 0.30, 0.0, 0.9);
        MAZE_MAX_STEPS = B.defineInRange("mazeMaxSteps", 600, 16, 100000);
        ASSEMBLY_COLLISION_PENALTY = B.defineInRange("collisionPenalty", 0.05, 0.0, 1.0);
        ASSEMBLY_QUALITY_FLOOR = B.defineInRange("qualityFloor", 0.25, 0.0, 1.0);
        B.pop();

        B.push("polish");
        POLISH_QUALITY_FULL = B.defineInRange("qualityFull", 1.0, 0.0, 1.0);
        POLISH_QUALITY_GOOD = B.defineInRange("qualityGood", 0.7, 0.0, 1.0);
        POLISH_QUALITY_POOR = B.defineInRange("qualityPoor", 0.4, 0.0, 1.0);
        POLISH_FULL_THRESHOLD_MS = B.defineInRange("fullThresholdMs", 1200, 1, 600000);
        POLISH_GOOD_THRESHOLD_MS = B.defineInRange("goodThresholdMs", 2500, 1, 600000);
        POLISH_GLOSS = B.comment("Draw a subtle fake-gloss highlight layer on polished parts (docs/54-A3, no shader/PBR needed)").define("gloss", true);
        B.pop();

        B.push("render");
        SHEATH_ON_BODY = B.comment("Show sheathed modular weapons on the player's waist/back when not held (docs/60 M4)").define("sheathOnBody", true);
        B.pop();

        B.push("dbe");
        DBE_ENABLED = B.comment("Soft-compat with DBE (星火引擎): play DBE actions for uchigatana draw/sheathe/attack when DBE is installed (docs/67)")
                .define("enabled", true);
        DBE_PACK_ID = B.comment("DBE action pack id (DBE 动作包 id)").define("packId", "default");
        DBE_SLOT_ID = B.comment("DBE action slot id (DBE 动作槽位 id，默认原生技能槽 __dbe_native_skill)")
                .define("slotId", "__dbe_native_skill");
        DBE_DRAW_ACTION = B.comment("DBE action id played when drawing the blade (拔刀动作)").define("drawAction", "katana_draw");
        DBE_SHEATHE_ACTION = B.comment("DBE action id played when sheathing (收刀动作)").define("sheatheAction", "katana_sheathe");
        DBE_ATTACK_ACTION = B.comment("DBE action id played on attack while drawn (攻击动作)").define("attackAction", "katana_attack");
        B.pop();

        B.push("form");
        FORM_STATIC_INHERIT = B.comment("Inherited fraction of base stats for a part that stays still").defineInRange("staticInherit", 0.5, 0.0, 1.0);
        FORM_MOVED_INHERIT = B.comment("Inherited fraction of base stats for a part that moved").defineInRange("movedInherit", 1.0, 0.0, 1.0);
        FORM_MOVED_EPSILON = B.comment("Displacement threshold in blocks for moved parts").defineInRange("movedEpsilon", 0.02, 0.0, 1.0);
        FORM_LOCK_DURING_ANIMATION = B.comment("Reject form switches while a switch animation is running").define("lockDuringAnimation", true);
        FORM_CHECK_FLOATING_ENDPOINTS_ONLY = B.define("checkFloatingEndpointsOnly", true);
        FORM_FLOATING_TOLERANCE = B.defineInRange("floatingTolerance", 0.05, 0.0, 1.0);
        FORM_NON_PRIMARY_BONUS_MIN = B.comment("Non-primary form effective bonus ratio at quality 0 (非主形态生效加成比例下限，默认 0.65)")
                .defineInRange("nonPrimaryBonusMin", 0.65, 0.0, 1.0);
        FORM_NON_PRIMARY_BONUS_MAX = B.comment("Non-primary form effective bonus ratio at quality 1 (非主形态生效加成比例上限，默认 0.85)")
                .defineInRange("nonPrimaryBonusMax", 0.85, 0.0, 1.0);
        FORM_SPEED_PENALTY_REDUCTION_MIN = B.comment("Non-primary attack-speed weight penalty reduction at quality 0 (非主形态攻速惩罚降幅下限，默认 0.20)")
                .defineInRange("nonPrimarySpeedPenaltyReductionMin", 0.20, 0.0, 1.0);
        FORM_SPEED_PENALTY_REDUCTION_MAX = B.comment("Non-primary attack-speed weight penalty reduction at quality 1 (非主形态攻速惩罚降幅上限，默认 0.40)")
                .defineInRange("nonPrimarySpeedPenaltyReductionMax", 0.40, 0.0, 1.0);
        FORM_DUAL_SPEED_BONUS = B.comment("Dual-wield attack speed offset bonus while active (双持生效时攻速偏移加成，默认 0.20)")
                .defineInRange("dualSpeedBonus", 0.20, -1.0, 4.0);
        FORM_DUAL_SECOND_STRIKE = B.comment("Dual-wield follow-up strike damage ratio on main-hand hit (双持副手追击伤害比例，默认 0.35)")
                .defineInRange("dualSecondStrike", 0.35, 0.0, 2.0);
        B.pop();

        B.push("replace");
        REPLACE_RESET_POLISH = B.comment("Reset polish of the replaced part").define("resetPolish", true);
        REPLACE_RETURN_OLD_MATERIAL = B.comment("Old material is never returned by design; keep this false").define("returnOldMaterial", false);
        B.pop();

        B.push("tool");
        TOOL_FELL_TREE_MAX_BLOCKS = B.comment("Max connected logs felled by an axe-form weapon (sneak disables)")
                .defineInRange("fellTreeMaxBlocks", 64, 1, 256);
        TOOL_AREA_MAX_BLOCKS = B.comment("Max extra blocks broken per area-mining action by material range (sneak disables)")
                .defineInRange("areaMineMaxBlocks", 36, 1, 256);
        B.pop();

        B.push("minigames");
        MINIGAMES_ENABLED = B.comment("Enable maze and 3x3 polish mini-games (temporarily disabled for balance rework; assembly and direct polish work without them)")
                .define("enabled", false);
        B.pop();

        B.push("refine");
        GEM_MAX_PER_PART = B.comment("Max gem sockets per part on a finished weapon").defineInRange("gemMaxPerPart", 2, 1, 6);
        GEM_DEFINITIONS = B.comment("Gem socket definitions: namespace:item=attr:value,attr:value")
                .defineListAllowEmpty("gemDefinitions", com.morrow.glorymod.refine.GemCatalog.defaultDefinitionLines(),
                        () -> "minecraft:diamond=attack:2.0", s -> s instanceof String str && str.indexOf('=') > 0 && str.indexOf(':') > 0);
        GEM_STYLES = B.comment("Gem 3D appearance per type: item=model:<octagon8|prism6|oval|pebble|drop|sphere12|hemisphere12>,tint:0xRRGGBB,scale:0.20,texture:namespace:path")
                .defineListAllowEmpty("gemStyles", com.morrow.glorymod.part.GemStyleCatalog.defaultStyleLines(),
                        () -> "minecraft:diamond=model:octagon8,tint:0xFF64B5F6,scale:0.20,texture:minecraft:textures/item/diamond.png",
                        s -> s instanceof String str && str.indexOf('=') > 0 && str.indexOf(':') > 0);
        INSCRIPTION_MAX_LENGTH = B.comment("Max characters of weapon inscription").defineInRange("inscriptionMaxLength", 24, 4, 40);
        B.pop();

        B.push("network");
        NETWORK_MAX_REQUESTS_PER_SECOND = B.defineInRange("maxRequestsPerSecond", 20, 1, 1000);
        NETWORK_MAX_BLUEPRINT_BYTES = B.defineInRange("maxBlueprintBytes", 2_000_000, 1024, 64_000_000);
        B.pop();

        B.push("budget");
        BUDGET_DEFAULT_MB = B.defineInRange("defaultBudgetMb", 1000, 1, 1_000_000);
        BUDGET_ALT_MB = B.defineInRange("altBudgetMb", 800, 1, 1_000_000);
        B.pop();

        B.push("material_cost");
        MATERIAL_COST_METAL_THRESHOLD_MB = B.comment("Metal tag: part material volume <= threshold consumes ingots, > threshold consumes blocks (金属标签：部件内该材料累计体积不超过阈值消耗锭，超过消耗块，默认 288)")
                .defineInRange("metalThresholdMb", 288, 1, 1_000_000);
        MATERIAL_COST_METAL_INGOT_MB = B.comment("Metal tag: mb per ingot when volume <= metalThresholdMb (金属标签：不超过阈值时每多少 mb 消耗 1 个锭，默认 144)")
                .defineInRange("metalIngotMb", 144, 1, 1_000_000);
        MATERIAL_COST_METAL_BLOCK_MB = B.comment("Metal tag: mb per block when volume > metalThresholdMb (金属标签：超过阈值时每多少 mb 消耗 1 个块，默认 1000)")
                .defineInRange("metalBlockMb", 1000, 1, 1_000_000);
        MATERIAL_COST_WOOD_UNIT_MB = B.comment("Wood tag: mb per oak log (木材标签：每多少 mb 消耗 1 个原木，默认 1000)")
                .defineInRange("woodUnitMb", 1000, 1, 1_000_000);
        MATERIAL_COST_OTHER_UNIT_MB = B.comment("Other tags (not metal/wood/magic): mb per corresponding item (其他标签：每多少 mb 消耗 1 个对应物品，默认 144)")
                .defineInRange("otherUnitMb", 144, 1, 1_000_000);
        MATERIAL_COST_MAGIC_UNIT_MB = B.comment("Magic tag (independent, not grouped with metal/wood/other): mb per corresponding item (魔法标签独立配置：每多少 mb 消耗 1 个对应物品，默认 1000)")
                .defineInRange("magicUnitMb", 1000, 1, 1_000_000);
        B.pop();

        B.push("stats");
        STAT_BASE_ATTACK = B.comment("Player base attack damage added to material/template/wtype attack bonuses (原版空手基础攻击 1.0)")
                .defineInRange("baseAttack", 1.0, 0.0, 100.0);
        STAT_BASE_ATTACK_SPEED = B.comment("Reference base attack speed (原版基础攻速 4.0；面板攻速 = 基础 + 偏移，最低 minAttackSpeed)")
                .defineInRange("baseAttackSpeed", 4.0, 0.1, 100.0);
        STAT_MIN_ATTACK_SPEED = B.comment("Minimum final attack speed (攻速最低值，默认 0.5)")
                .defineInRange("minAttackSpeed", 0.5, -100.0, 100.0);
        STAT_CORE_ATTRIBUTE_MULTIPLIER = B.comment("Legacy core-slot attribute multiplier kept for config compatibility; current per-slot direction multipliers live in SlotRoles (旧核心槽统一倍率，已由 SlotRoles 槽位方向系数取代，仅保留兼容)")
                .defineInRange("coreAttributeMultiplier", 1.2, 0.0, 100.0);
        STAT_GAUSSIAN_SIGMA_RATIO = B.comment("Default sigma ratio for material volume standard-normal curve: sigma = basisMb * ratio (材料属性体积正态分布标准差比例，材料 JSON 可用 attributeBasis.sigmaMb 覆盖)")
                .defineInRange("gaussianSigmaRatio", 0.75, 0.01, 100.0);
        STAT_WEIGHT_SCALE = B.comment("Weight scale: weight(kg) = density(g/cm3) * volumeMb / 1000 * weightScale (重量换算系数)")
                .defineInRange("weightScale", 1.0, 0.0, 1000.0);
        STAT_WEIGHT_FREE_KG = B.comment("Weight (kg) exempt from attack-speed penalty (免罚重量 kg)")
                .defineInRange("weightFreeKg", 0.25, 0.0, 1000.0);
        STAT_WEIGHT_SPEED_PENALTY_PER_KG = B.comment("Final attack speed deducted per kg above weightFreeKg (每超出 1kg 扣除的攻速)")
                .defineInRange("weightAttackSpeedPenaltyPerKg", 0.15, 0.0, 100.0);
        STAT_ENTITY_INTERACTION_RANGE_BASE = B.comment("Vanilla player entity interaction range base (原版玩家实体交互距离基准值，默认 3.0；实际攻击距离 = 该值 + max(0, 模型长度 − reachReferenceLength))")
                .defineInRange("entityInteractionRangeBase", 3.0, 0.0, 100.0);
        STAT_REACH_REFERENCE_LENGTH = B.comment("Model reach treated as vanilla-standard length: weapons no longer than this keep vanilla attack range (模型长度参考值，默认 1.0 格；超出部分 1:1 加在原版攻击距离上)")
                .defineInRange("reachReferenceLength", 1.0, 0.0, 100.0);
        B.pop();

        SPEC = B.build();
    }

    private GloryConfig() {
    }

    /** 生成 MaterialCostRules.Params（按标签配置的材料消耗规则，运行期调用，需配置已加载）。 */
    public static com.morrow.glorymod.material.MaterialCostRules.Params materialCostParams() {
        return new com.morrow.glorymod.material.MaterialCostRules.Params(
                MATERIAL_COST_METAL_THRESHOLD_MB.get(),
                MATERIAL_COST_METAL_INGOT_MB.get(),
                MATERIAL_COST_METAL_BLOCK_MB.get(),
                MATERIAL_COST_WOOD_UNIT_MB.get(),
                MATERIAL_COST_OTHER_UNIT_MB.get(),
                MATERIAL_COST_MAGIC_UNIT_MB.get());
    }

    /** 生成 StatFormulas.Params（运行期调用，需配置已加载）。 */
    public static com.morrow.glorymod.material.StatFormulas.Params statParams() {
        return new com.morrow.glorymod.material.StatFormulas.Params(
                STAT_BASE_ATTACK.get(),
                STAT_BASE_ATTACK_SPEED.get(),
                STAT_MIN_ATTACK_SPEED.get(),
                STAT_CORE_ATTRIBUTE_MULTIPLIER.get(),
                STAT_GAUSSIAN_SIGMA_RATIO.get(),
                STAT_WEIGHT_SCALE.get(),
                STAT_WEIGHT_FREE_KG.get(),
                STAT_WEIGHT_SPEED_PENALTY_PER_KG.get());
    }

    /** 生成形态切换规则参数（运行期调用，需配置已加载）。 */
    public static com.morrow.glorymod.form.FormRules.Params formRuleParams() {
        return new com.morrow.glorymod.form.FormRules.Params(
                FORM_NON_PRIMARY_BONUS_MIN.get(),
                FORM_NON_PRIMARY_BONUS_MAX.get(),
                FORM_SPEED_PENALTY_REDUCTION_MIN.get(),
                FORM_SPEED_PENALTY_REDUCTION_MAX.get(),
                FORM_DUAL_SPEED_BONUS.get(),
                FORM_DUAL_SECOND_STRIKE.get());
    }

}
