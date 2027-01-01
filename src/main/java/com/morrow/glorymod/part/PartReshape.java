package com.morrow.glorymod.part;

import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.material.MaterialCostRules;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;

/**
 * 成品部件改形（docs/60 M3）的纯规则：幅度限制、fills 按体积比缩放、补料计算。
 *
 * <ul>
 *   <li>幅度：长/宽/厚缩放 ∈ [0.75, 1.25]，锥度 ∈ [-0.5, 0.5]；</li>
 *   <li>fills 各条按 {@code round(旧体积 × 体积比)} 缩放（体积比 = 新网格体积 / 旧网格体积）；</li>
 *   <li>补料只取放大增量（{@code max(0, 新 - 旧)}）并按 {@link MaterialCostRules} 折算物品；缩小不退料。</li>
 * </ul>
 */
public final class PartReshape {

    public static final float MIN_SCALE = 0.75f;
    public static final float MAX_SCALE = 1.25f;
    public static final float MIN_TAPER = -0.5f;
    public static final float MAX_TAPER = 0.5f;

    private PartReshape() {
    }

    public static boolean valid(float sx, float sy, float sz, float taper) {
        if (!inScale(sx) || !inScale(sy) || !inScale(sz)) {
            return false;
        }
        if (!Float.isFinite(taper) || taper < MIN_TAPER || taper > MAX_TAPER) {
            return false;
        }
        // 完全没变化视为无效（避免无意义提交）
        return Math.abs(sx - 1f) > 1e-4f || Math.abs(sy - 1f) > 1e-4f
                || Math.abs(sz - 1f) > 1e-4f || Math.abs(taper) > 1e-4f;
    }

    public static boolean inScale(float s) {
        return Float.isFinite(s) && s >= MIN_SCALE && s <= MAX_SCALE;
    }

    /** 按体积比缩放各条 fill 体积（至少 1mb；原本为 0/负的条目保持 0）。 */
    public static List<MaterialFill> scaleFills(List<MaterialFill> fills, double ratio) {
        if (fills == null || fills.isEmpty()) {
            return List.of();
        }
        double r = Double.isFinite(ratio) && ratio > 0 ? ratio : 1.0;
        List<MaterialFill> out = new ArrayList<>(fills.size());
        for (MaterialFill f : fills) {
            int old = Math.max(0, f.volumeMb());
            int nv = old <= 0 ? 0 : Math.max(1, (int) Math.round(old * r));
            out.add(new MaterialFill(f.materialId(), nv, f.group(), f.form()));
        }
        return List.copyOf(out);
    }

    /** 改形后的部件预算：随放大抬高到至少等于新 fills 总量，缩小不回退；不超过上限（返回 -1 表示超限）。 */
    public static int newBudget(int oldBudget, List<MaterialFill> newFills, int maxBudgetMb) {
        int total = totalMb(newFills);
        int b = Math.max(Math.max(1, oldBudget), total);
        if (b > maxBudgetMb) {
            return -1;
        }
        return b;
    }

    public static int totalMb(List<MaterialFill> fills) {
        int sum = 0;
        if (fills != null) {
            for (MaterialFill f : fills) {
                sum += Math.max(0, f.volumeMb());
            }
        }
        return sum;
    }

    /** 一次补料需求：物品 id、数量、对应材料、补的体积。 */
    public record Need(ResourceLocation item, int units, ResourceLocation material, int extraVolume) {
    }

    public static List<Need> extraNeeds(List<MaterialFill> before, List<MaterialFill> after) {
        return extraNeeds(before, after, com.morrow.glorymod.config.data.GloryData::material);
    }

    /** 仅对放大的那部分体积收料（缩小不退料）：逐条比较同下标 fill 的体积增量。 */
    public static List<Need> extraNeeds(List<MaterialFill> before, List<MaterialFill> after,
                                        Function<ResourceLocation, MaterialDef> lookup) {
        if (after == null || after.isEmpty()) {
            return List.of();
        }
        List<Need> out = new ArrayList<>();
        for (int i = 0; i < after.size(); i++) {
            MaterialFill a = after.get(i);
            MaterialFill b = before != null && i < before.size() ? before.get(i) : null;
            int oldMb = b == null ? 0 : Math.max(0, b.volumeMb());
            int extra = Math.max(0, a.volumeMb() - oldMb);
            if (extra <= 0) {
                continue;
            }
            MaterialDef def = lookup == null ? null : lookup.apply(a.materialId());
            if (def == null) {
                continue;
            }
            String form = a.form() != null ? a.form() : (b == null ? null : b.form());
            var quote = MaterialCostRules.quoteForVolume(def, form, extra);
            if (quote.isPresent()) {
                out.add(new Need(quote.get().itemId(), quote.get().units(), a.materialId(), extra));
            }
        }
        return List.copyOf(out);
    }

    /** 同步缩放部件记录的 meshSize（若有 3 个分量：对应 x/y/z 缩放系数）。 */
    public static List<Float> scaleMeshSize(List<Float> meshSize, float sx, float sy, float sz) {
        if (meshSize == null || meshSize.size() != 3) {
            return meshSize == null ? List.of() : meshSize;
        }
        float[] f = {sx, sy, sz};
        List<Float> out = new ArrayList<>(3);
        for (int i = 0; i < 3; i++) {
            float v = meshSize.get(i) == null ? 0f : meshSize.get(i);
            out.add(v * f[i]);
        }
        return List.copyOf(out);
    }
}
