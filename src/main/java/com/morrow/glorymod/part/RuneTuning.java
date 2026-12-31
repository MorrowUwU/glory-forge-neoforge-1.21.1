package com.morrow.glorymod.part;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.material.StatFormulas;
import java.util.List;
import java.util.Locale;
import net.minecraft.resources.ResourceLocation;

/**
 * 铭文 / 金部件 / 笔墨规则（纯函数，客户端与服务端共用）：
 *
 * <ul>
 *   <li><b>金部件</b>：凡含有 {@code glory_forge:gold} 材料的部件拥有 2 个铭文槽（普通部件 1 个）；</li>
 *   <li><b>金纹增幅</b>：按各部件内金材料总体积走材料体积曲线（≤288 正态递减、&gt;288 线性增加）求和后向下取整，
 *       得到整把武器的全局额外铭文等级（上限 {@value #MAX_EXTRA_LEVELS}）；
 *       无金部件时为 0（铭文不能超过原版附魔上限）；有金部件时，所有铭文实际等级 = 基础等级 + 金纹增幅（可超过原版上限）；</li>
 *   <li><b>篆铭笔 / 玄砂墨</b>：五档（0 下品 ~ 4 神品）。绘制一次铭文消耗：笔耐久 = max(2, 目标等级×2)，
 *       以及 1 个品级不低于「目标等级对应墨品」的玄砂墨；目标等级对应墨品：1~2 下品、3 凡品、4 玄品、5 灵品、≥6 神品。
 *       成功率 = 笔档基础成功率(55/70/82/92/100%) − 20%×（笔档低于需求墨品的档数），最低 5%；
 *       失败仍消耗笔耐久与墨，并扣除目标部件 10% 完整度（不低于最低完整度）。</li>
 * </ul>
 */
public final class RuneTuning {

    private RuneTuning() {
    }

    public static final ResourceLocation GOLD_ID = ResourceLocation.fromNamespaceAndPath("glory_forge", "gold");
    public static final int BASIS_MB = 288;
    public static final int MAX_EXTRA_LEVELS = 5;
    public static final int RUNE_SLOTS_GOLD = 2;
    public static final int RUNE_SLOTS_DEFAULT = 1;
    public static final int GRADE_COUNT = 5;
    public static final int GRADE_LOW = 0;
    public static final int GRADE_COMMON = 1;
    public static final int GRADE_REFINED = 2;
    public static final int GRADE_SPIRIT = 3;
    public static final int GRADE_DIVINE = 4;

    public static final String[] GRADE_NAMES = {"下品", "凡品", "玄品", "灵品", "神品"};
    public static final String[] GRADE_TAGS = {"最差", "下", "中", "上", "最好"};
    public static final String[] PEN_IDS = {"pen_low", "pen_common", "pen_refined", "pen_spirit", "pen_divine"};
    public static final String[] INK_IDS = {"ink_low", "ink_common", "ink_refined", "ink_spirit", "ink_divine"};
    /** 笔最大耐久（从下品到神品）。 */
    public static final int[] PEN_MAX_DAMAGE = {64, 128, 256, 512, 1024};
    /** 笔的基础成功率（同档/足够品级时，从下品到神品）。 */
    public static final float[] PEN_BASE_SUCCESS = {0.55f, 0.70f, 0.82f, 0.92f, 1.00f};
    public static final float CROSS_TIER_PENALTY = 0.20f;
    public static final float MIN_SUCCESS = 0.05f;
    public static final float FAILURE_INTEGRITY_LOSS = 0.10f;

    // ------------------------------------------------------------------ 金部件铭文槽 / 增幅

    /** 该部件填充的纯 gold 材料总体积（mb）；无金=0。 */
    public static int goldVolume(PartState part) {
        if (part == null) {
            return 0;
        }
        long total = 0;
        for (MaterialFill f : part.fills()) {
            if (GOLD_ID.equals(f.materialId()) && f.volumeMb() > 0) {
                total += f.volumeMb();
            }
        }
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    public static boolean containsGold(PartState part) {
        return goldVolume(part) > 0;
    }

    /** 部件铭文槽数量：含金部件 2 个，其余 1 个。 */
    public static int runeSlots(PartState part) {
        return containsGold(part) ? RUNE_SLOTS_GOLD : RUNE_SLOTS_DEFAULT;
    }

    /** 单个金部件的铭文额外等级贡献（小数，按金体积曲线）；无金返回 0。 */
    public static double goldRunePower(PartState part) {
        int goldMb = goldVolume(part);
        if (goldMb <= 0) {
            return 0.0;
        }
        StatFormulas.Params sp = StatFormulas.params();
        return StatFormulas.gaussianFactor(goldMb, BASIS_MB, 0.0, sp.gaussianSigmaRatio());
    }

    /** 整把武器的金纹增幅（额外铭文等级上限）= floor(Σ 各部件金体积曲线)，封顶 {@value #MAX_EXTRA_LEVELS}。 */
    public static int extraRuneLevels(List<PartState> parts) {
        if (parts == null || parts.isEmpty()) {
            return 0;
        }
        double total = 0.0;
        for (PartState p : parts) {
            total += goldRunePower(p);
        }
        int levels = (int) Math.floor(total + 1e-9);
        return Math.max(0, Math.min(MAX_EXTRA_LEVELS, levels));
    }

    /** 金纹增幅对「风羽」减重的额外加成：每额外 1 级增加 权重/最高等级 的减重比例。 */
    public static float extraLightness(com.morrow.glorymod.craft.Rules rules, String runeName, int extraLevels) {
        if (extraLevels <= 0 || runeName == null || runeName.isEmpty() || rules == null) {
            return 0f;
        }
        for (com.morrow.glorymod.craft.Rules.Rune r : rules.runes) {
            if (runeName.equals(r.name()) && r.weight() > 0f && r.level() > 0) {
                return extraLevels * (r.weight() / r.level());
            }
        }
        return 0f;
    }

    /** 部件实际生效的总减重（双槽风羽 + 金纹增幅额外减重），上限 0.9。 */
    public static float totalLightness(Finish finish, int extraLevels) {
        if (finish == null) {
            return 0f;
        }
        float base = finish.totalLightness();
        if (extraLevels > 0) {
            var rules = com.morrow.glorymod.craft.Rules.get();
            base += extraLightness(rules, finish.rune(), extraLevels);
            base += extraLightness(rules, finish.rune2(), extraLevels);
        }
        return Math.max(0f, Math.min(Finish.MAX_TOTAL_LIGHTNESS, base));
    }

    // ------------------------------------------------------------------ 铭文等级 → 墨品 / 笔耐久 / 成功率

    /** 目标铭文等级所需最低墨品：1~2 下品、3 凡品、4 玄品、5 灵品、≥6 神品。 */
    public static int inkGradeForLevel(int level) {
        if (level <= 2) return GRADE_LOW;
        if (level == 3) return GRADE_COMMON;
        if (level == 4) return GRADE_REFINED;
        if (level == 5) return GRADE_SPIRIT;
        return GRADE_DIVINE;
    }

    /** 绘制一次该等级的铭文需要消耗的笔耐久：max(2, 等级×2)。 */
    public static int penDurabilityCost(int level) {
        return Math.max(2, Math.max(0, level) * 2);
    }

    /** 绘制成功率：笔档基础成功率 − 20%×越级档数，最低 5%。 */
    public static float successChance(int penGrade, int requiredInkGrade) {
        int pg = Math.max(0, Math.min(GRADE_COUNT - 1, penGrade));
        int req = Math.max(0, Math.min(GRADE_COUNT - 1, requiredInkGrade));
        int gap = Math.max(0, req - pg);
        return Math.max(MIN_SUCCESS, PEN_BASE_SUCCESS[pg] - CROSS_TIER_PENALTY * gap);
    }

    public static String gradeName(int grade) {
        return GRADE_NAMES[Math.max(0, Math.min(GRADE_COUNT - 1, grade))];
    }

    public static String gradeTag(int grade) {
        return GRADE_TAGS[Math.max(0, Math.min(GRADE_COUNT - 1, grade))];
    }

    public static String penDisplayName(int grade) {
        return gradeName(grade) + "·篆铭笔";
    }

    public static String inkDisplayName(int grade) {
        return gradeName(grade) + "·玄砂墨";
    }

    /** 按物品注册名（path）查笔档位；非笔返回 -1。 */
    public static int penGradeByPath(String path) {
        if (path == null) return -1;
        String p = path.toLowerCase(Locale.ROOT);
        for (int i = 0; i < PEN_IDS.length; i++) if (PEN_IDS[i].equals(p)) return i;
        return -1;
    }

    /** 按物品注册名（path）查墨档位；非墨返回 -1。 */
    public static int inkGradeByPath(String path) {
        if (path == null) return -1;
        String p = path.toLowerCase(Locale.ROOT);
        for (int i = 0; i < INK_IDS.length; i++) if (INK_IDS[i].equals(p)) return i;
        return -1;
    }

    public static ResourceLocation penId(int grade) {
        int g = Math.max(0, Math.min(GRADE_COUNT - 1, grade));
        return ResourceLocation.fromNamespaceAndPath("glory_forge", PEN_IDS[g]);
    }

    public static ResourceLocation inkId(int grade) {
        int g = Math.max(0, Math.min(GRADE_COUNT - 1, grade));
        return ResourceLocation.fromNamespaceAndPath("glory_forge", INK_IDS[g]);
    }
}
