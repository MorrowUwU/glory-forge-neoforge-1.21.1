package com.morrow.glorymod.replace;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 替换前后属性对比（纯函数；属性键并集，按名称排序，delta = after - before 四舍五入 3 位）。 */
public final class ReplaceDiff {

    private ReplaceDiff() {
    }

    public static List<AttrDiff> diff(Map<String, Double> before, Map<String, Double> after) {
        Set<String> keys = new LinkedHashSet<>();
        if (before != null) {
            keys.addAll(before.keySet());
        }
        if (after != null) {
            keys.addAll(after.keySet());
        }
        List<String> sorted = new ArrayList<>(keys);
        Collections.sort(sorted);
        List<AttrDiff> out = new ArrayList<>(sorted.size());
        for (String key : sorted) {
            double b = before == null ? 0.0 : before.getOrDefault(key, 0.0);
            double a = after == null ? 0.0 : after.getOrDefault(key, 0.0);
            out.add(new AttrDiff(key, round3(b), round3(a), round3(a - b)));
        }
        return List.copyOf(out);
    }

    private static double round3(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }
}
