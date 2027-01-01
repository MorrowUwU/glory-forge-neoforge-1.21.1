package com.morrow.glorymod.part;

import java.util.List;

/**
 * 部件重叠校验：按 AABB 相交体积 / 较小部件体积 计算重叠比例，超过阈值即不通过。
 * （M3 用 AABB 近似；忽略旋转，旋转感知的 OBB/SAT 留作后续增强。）
 */
public final class OverlapValidator {

    private OverlapValidator() {
    }

    /** @return 超过阈值的两个部件 id（按列表顺序找到的第一对），没有则 null */
    public static String[] findTooMuchOverlap(List<PartState> parts, double threshold) {
        for (int i = 0; i < parts.size(); i++) {
            for (int j = i + 1; j < parts.size(); j++) {
                PartState a = parts.get(i);
                PartState b = parts.get(j);
                if (com.morrow.glorymod.material.SlotRoles.isSheath(a) || com.morrow.glorymod.material.SlotRoles.isSheath(b)) {
                    continue;
                }
                double ratio = overlapRatio(a, b);
                if (ratio > threshold + 1e-9) {
                    return new String[]{a.partId(), b.partId()};
                }
            }
        }
        return null;
    }

    /** 相交体积 / min(volA, volB)；不相交为 0。 */
    public static double overlapRatio(PartState a, PartState b) {
        float[] sa = PartSizes.scaledCubeSize(a);
        float[] sb = PartSizes.scaledCubeSize(b);
        TransformData ta = a.transform();
        TransformData tb = b.transform();

        float dx = Math.min(ta.px() + sa[0] / 2, tb.px() + sb[0] / 2) - Math.max(ta.px() - sa[0] / 2, tb.px() - sb[0] / 2);
        float dy = Math.min(ta.py() + sa[1] / 2, tb.py() + sb[1] / 2) - Math.max(ta.py() - sa[1] / 2, tb.py() - sb[1] / 2);
        float dz = Math.min(ta.pz() + sa[2] / 2, tb.pz() + sb[2] / 2) - Math.max(ta.pz() - sa[2] / 2, tb.pz() - sb[2] / 2);
        if (dx <= 0 || dy <= 0 || dz <= 0) {
            return 0.0;
        }
        double inter = (double) dx * dy * dz;
        double volA = (double) sa[0] * sa[1] * sa[2];
        double volB = (double) sb[0] * sb[1] * sb[2];
        double minVol = Math.min(volA, volB);
        return minVol <= 0 ? 1.0 : inter / minVol;
    }
}
