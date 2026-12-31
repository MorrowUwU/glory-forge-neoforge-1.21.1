package com.morrow.glorymod.material;

import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.weapon.MiningProfile;
import com.morrow.glorymod.weapon.WeaponReach;
import com.morrow.glorymod.weapon.WeaponStats;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.level.block.Block;

/**
 * 材料 → 挖掘等级 / 挖掘速度 / 连锁范围 / 工具规则的纯函数解析器。
 *
 * <p>主导材料 = 全部部件 fills 中累计填充体积（mb）最大的材料（并列取最先出现者）。</p>
 */
public final class MaterialMining {

    private MaterialMining() {
    }

    /** 主导材料 id（按体积总和最大；无填充返回 null）。 */
    public static ResourceLocation dominantMaterial(List<PartState> parts) {
        if (parts == null || parts.isEmpty()) {
            return null;
        }
        Map<ResourceLocation, Long> volumeByMaterial = new LinkedHashMap<>();
        for (PartState p : parts) {
            for (MaterialFill f : p.fills()) {
                if (f.materialId() != null && f.volumeMb() > 0) {
                    volumeByMaterial.merge(f.materialId(), (long) f.volumeMb(), Long::sum);
                }
            }
        }
        ResourceLocation best = null;
        long bestVol = 0L;
        for (Map.Entry<ResourceLocation, Long> e : volumeByMaterial.entrySet()) {
            if (e.getValue() > bestVol) {
                bestVol = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }

    public static String normalizeLevel(String raw, String fallback) {
        String s = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) {
            s = fallback == null || fallback.isBlank() ? "stone" : fallback.trim().toLowerCase(Locale.ROOT);
        }
        return switch (s) {
            case "wood", "wooden" -> "wood";
            case "stone" -> "stone";
            case "copper" -> "copper";
            case "iron" -> "iron";
            case "diamond" -> "diamond";
            case "netherite" -> "netherite";
            case "gold", "golden" -> "gold";
            case "0" -> "wood";
            case "1" -> "stone";
            case "2" -> "iron";
            case "3" -> "diamond";
            case "4" -> "netherite";
            default -> "stone";
        };
    }

    /** 等级键 → 原版 Tiers（决定 requires_tool 掉落过滤规则）。铜级使用石级挖掘等级（与原版石镐同级掉落）。 */
    public static Tiers tierByName(String level) {
        String norm = normalizeLevel(level, "stone");
        return switch (norm) {
            case "wood" -> Tiers.WOOD;
            case "iron" -> Tiers.IRON;
            case "diamond" -> Tiers.DIAMOND;
            case "netherite" -> Tiers.NETHERITE;
            case "gold" -> Tiers.GOLD;
            default -> Tiers.STONE;
        };
    }

    /** 中文挖掘等级标签（tooltip 用）。 */
    public static String levelLabel(String level) {
        String norm = normalizeLevel(level, "stone");
        return switch (norm) {
            case "wood" -> "木级";
            case "copper" -> "铜级（石级挖掘）";
            case "iron" -> "铁级";
            case "diamond" -> "钻石级";
            case "netherite" -> "下界合金级";
            case "gold" -> "金级";
            default -> "石级";
        };
    }

    /** 范围规格化：夹在 1..5 并取奇数（偶数向上取奇，如 2→3、4→5）。 */
    public static int normalizeRange(int range) {
        int r = Math.max(1, Math.min(5, range));
        if (r % 2 == 0) {
            r = Math.min(5, r + 1);
        }
        return r;
    }

    public static String defaultMineTag(String behavior) {
        return switch (behavior) {
            case "pickaxe" -> "minecraft:mineable/pickaxe";
            case "axe" -> "minecraft:mineable/axe";
            case "shovel" -> "minecraft:mineable/shovel";
            case "hoe" -> "minecraft:mineable/hoe";
            default -> "";
        };
    }

    /** 根据当前部件材料与武器类型定义计算挖掘配置。 */
    public static MiningProfile resolveProfile(List<PartState> parts,
                                               Function<ResourceLocation, MaterialDef> materialLookup,
                                               WeaponTypeDef typeDef,
                                               ResourceLocation typeId) {
        String behavior = typeDef != null && typeDef.mechanics() != null
                && !typeDef.mechanics().behavior().isBlank()
                ? typeDef.mechanics().behavior().trim().toLowerCase(Locale.ROOT)
                : (typeId != null ? typeId.getPath() : "sword");

        ResourceLocation domId = dominantMaterial(parts);
        MaterialDef mat = domId != null && materialLookup != null ? materialLookup.apply(domId) : null;

        String fallbackLevel = typeDef != null && typeDef.tool() != null ? typeDef.tool().level() : "stone";
        String level = normalizeLevel(
                mat != null ? mat.mining().level() : "", fallbackLevel);

        float speed = 0f;
        if (mat != null) {
            speed = mat.mining().speed();
        }
        if (!(speed > 0.01f)) {
            speed = tierByName(level).getSpeed();
        }

        int range = mat != null ? normalizeRange(mat.mining().range()) : 1;

        String mineTag = typeDef != null && typeDef.mechanics() != null
                ? typeDef.mechanics().mineTag().trim() : "";
        if (mineTag.isEmpty()) {
            mineTag = defaultMineTag(behavior);
        }

        boolean chainMine = typeDef != null && typeDef.mechanics() != null && typeDef.mechanics().chainMine();

        return new MiningProfile(level, speed, range, mineTag, behavior, chainMine);
    }

    /** 构造原版 Tool 组件（决定 getDestroySpeed、isCorrectToolForDrops 与每挖一格耐久损耗）。 */
    public static Tool buildTool(MiningProfile mp, WeaponTypeDef typeDef) {
        int damagePerBlock = typeDef != null && typeDef.tool() != null
                ? Math.max(1, Math.min(100, typeDef.tool().damagePerBlock())) : 1;
        String behavior = mp.behavior();

        // 剑/剪刀/重锤/三叉戟使用原版专属 Tool 规则（蜘蛛网/树叶/羊毛等效率特性完整保留）
        if ("sword".equals(behavior)) {
            Tool base = SwordItem.createToolProperties();
            return new Tool(base.rules(), base.defaultMiningSpeed(), damagePerBlock);
        }
        if ("shears".equals(behavior)) {
            Tool base = ShearsItem.createToolProperties();
            return new Tool(base.rules(), base.defaultMiningSpeed(), 1);
        }
        if ("mace".equals(behavior)) {
            Tool base = MaceItem.createToolProperties();
            return new Tool(base.rules(), base.defaultMiningSpeed(), damagePerBlock);
        }
        if ("trident".equals(behavior)) {
            Tool base = TridentItem.createToolProperties();
            return new Tool(base.rules(), base.defaultMiningSpeed(), damagePerBlock);
        }

        if (mp.mineTag() != null && !mp.mineTag().isBlank()) {
            ResourceLocation tagRl = ResourceLocation.tryParse(mp.mineTag());
            if (tagRl != null) {
                TagKey<Block> tag = TagKey.create(Registries.BLOCK, tagRl);
                Tiers tier = tierByName(mp.level());
                // 与原版 Tier.createToolProperties 完全一致的两段规则顺序：先否定超等级方块掉落，再给对应可挖标签速度
                List<Tool.Rule> rules = List.of(
                        Tool.Rule.deniesDrops(tier.getIncorrectBlocksForDrops()),
                        Tool.Rule.minesAndDrops(tag, mp.speed())
                );
                return new Tool(rules, 1.0f, damagePerBlock);
            }
        }
        return new Tool(List.of(), 1.0f, damagePerBlock);
    }

    /** 形态连锁规则：仅主形态允许连锁（非主形态强制关闭 chainMine，其余挖掘配置不变）。 */
    public static MiningProfile applyFormChainRule(MiningProfile profile, boolean primaryForm) {
        if (profile == null) {
            return null;
        }
        if (!primaryForm && profile.chainMine()) {
            return profile.withChainMine(false);
        }
        return profile;
    }

    /** 原版玩家实体交互距离基础值（找不到配置时回退值）。 */
    public static final double DEFAULT_ENTITY_INTERACTION_RANGE = 3.0;

    /**
     * 武器攻击距离（模型长度）→ 实体交互距离属性修饰量：基于原版玩家基础交互距离（3.0）修正——
     * 修饰量 = {@code max(0, 模型长度 − 参考长度)}（默认参考 1.0 格），因此面板攻击距离 = 原版基准 + 超出参考长度的部分，
     * 短武器不再被扣到原版距离以下（见 {@link com.morrow.glorymod.weapon.WeaponReach#effectiveReach(double)}）。
     */
    public static double reachModifierAmount(double reach) {
        return com.morrow.glorymod.weapon.WeaponReach.reachModifierAmount(reach);
    }

    /** 攻击距离修饰符 id。 */
    public static final net.minecraft.resources.ResourceLocation REACH_MODIFIER_ID =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("glory_forge", "weapon_reach");

    /** 构造武器攻击伤害/攻击速度/攻击距离属性修饰符（tooltip 由自定义中文行展示，故关闭原版英文 tooltip 防重复）。 */
    public static ItemAttributeModifiers buildAttributeModifiers(WeaponStats stats) {
        StatFormulas.Params sp = StatFormulas.params();
        double baseAttack = sp.baseAttack();
        double attack = stats != null ? Math.max(0.0, stats.attribute("attack", baseAttack + 1.0)) : baseAttack + 1.0;
        // 原版玩家基础攻击伤害为 1.0，ADD_VALUE 修饰量 = attack - 1.0 使最终面板伤害恰好等于 attack
        double attackAdd = Math.max(-0.9, attack - 1.0);
        // stats 中的 attackSpeed 是相对 baseAttackSpeed 的偏移（默认 4.0）；原版 ATTACK_SPEED 基础值为 4.0
        double rawOffset = stats != null ? stats.attribute("attackSpeed", 0.0) : 0.0;
        double speedOffset = sp.baseAttackSpeed() + rawOffset - 4.0;
        // 最终攻速（4.0 + speedOffset）不低于 minAttackSpeed（默认 0.5）
        double minOffset = sp.minAttackSpeed() - 4.0;
        speedOffset = Math.max(minOffset, Math.min(26.0, speedOffset));

        ItemAttributeModifiers.Builder builder = ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE,
                        new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, attackAdd,
                                AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED,
                        new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, speedOffset,
                                AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND);
        double reach = stats != null ? stats.attribute(WeaponReach.ATTR, 0.0) : 0.0;
        double reachBonus = reach > 0.0 ? reachModifierAmount(reach) : 0.0;
        if (reach > 0.0 && reachBonus > 0.0) {
            builder = builder.add(Attributes.ENTITY_INTERACTION_RANGE,
                    new AttributeModifier(REACH_MODIFIER_ID, reachBonus,
                            AttributeModifier.Operation.ADD_VALUE),
                    EquipmentSlotGroup.MAINHAND);
        }
        return builder.build().withTooltip(false);
    }
}
