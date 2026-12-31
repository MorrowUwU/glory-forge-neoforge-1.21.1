package com.morrow.glorymod.form;

import com.morrow.glorymod.part.TransformData;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 形态切换的属性继承（M6，纯函数）：
 * 部件未移动（位移量 ≤ movedEpsilon）→ 继承比例 staticInherit（默认 0.50）；
 * 部件发生移动 → 继承比例 movedInherit（默认 1.00）；比例均来自服务端 TOML [form]。
 */
public final class AttrInheritance {

    public record Params(double staticInherit, double movedInherit, double movedEpsilon) {
        public Params {
            staticInherit = clamp01(staticInherit);
            movedInherit = clamp01(movedInherit);
            movedEpsilon = Math.max(0.0, movedEpsilon);
        }

        private static double clamp01(double v) {
            return v < 0.0 ? 0.0 : (v > 1.0 ? 1.0 : v);
        }
    }

    private AttrInheritance() {
    }

    /**
     * 变换是否发生“移动”：位置距离、四元数差异（1-|dot|）或缩放差任一超过 epsilon 即视为移动。
     */
    public static boolean isMoved(TransformData a, TransformData b, double epsilon) {
        if (a == null || b == null) {
            return false;
        }
        double dx = (double) a.px() - b.px();
        double dy = (double) a.py() - b.py();
        double dz = (double) a.pz() - b.pz();
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist > epsilon) {
            return true;
        }
        double dot = (double) a.qx() * b.qx() + (double) a.qy() * b.qy()
                + (double) a.qz() * b.qz() + (double) a.qw() * b.qw();
        double qDiff = 1.0 - Math.min(1.0, Math.abs(dot));
        if (qDiff > epsilon) {
            return true;
        }
        double dScale = Math.max(Math.abs((double) a.sx() - b.sx()),
                Math.max(Math.abs((double) a.sy() - b.sy()), Math.abs((double) a.sz() - b.sz())));
        return dScale > epsilon;
    }

    /**
     * 逐部件按移动与否缩放基础属性并求和。
     *
     * @param partBase     partId → (属性名 → 该部件基础值)
     * @param movedByPart  partId → 是否移动（缺失按 false 静止处理）
     * @param params       继承比例
     * @return 属性名 → 继承后的值（未四舍五入，由 FormSwitcher 统一舍入）
     */
    public static Map<String, Double> inherit(Map<String, Map<String, Double>> partBase,
                                              Map<String, Boolean> movedByPart,
                                              Params params) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (partBase == null) {
            return out;
        }
        for (Map.Entry<String, Map<String, Double>> entry : partBase.entrySet()) {
            double factor = Boolean.TRUE.equals(movedByPart == null ? null : movedByPart.get(entry.getKey()))
                    ? params.movedInherit() : params.staticInherit();
            for (Map.Entry<String, Double> attr : entry.getValue().entrySet()) {
                out.merge(attr.getKey(), attr.getValue() * factor, Double::sum);
            }
        }
        return out;
    }
}
