package com.morrow.glorymod.form;

import com.morrow.glorymod.part.PartSizes;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.List;

/**
 * 变形端点浮空校验（M6）：只校验动画前后两个静态端点，过程不判定；
 * 魔法部件（allowFloating=true）豁免；非魔法部件必须以 grip（握柄，核心部件）所在物理接触分量为主体
 * 与之连通（AABB 距离 ≤ tolerance，基于忽略旋转的 AABB 近似，与 OverlapValidator 一致）；
 * 无 grip 时依次回退 handle / 首个非魔法部件。单部件武器视为整体，不判浮空。
 */
public final class FloatingCheck {

    private FloatingCheck() {
    }

    public static boolean isEndpointValid(List<PartState> parts, double tolerance) {
        return physicalFloatingPartIds(parts, tolerance).isEmpty();
    }

    /**
     * 组装用物理连通浮空检测：所有非魔法部件（allowFloating=false）必须在 grip（握柄）所在的物理接触连通分量内
     * （接触判定为忽略旋转的 AABB 距离 ≤ tolerance）。grip 作为核心基础参照：即使其他分量更大，也以 grip 所在分量为主体；
     * 无 grip 时回退 handle，再回退首个非魔法部件。返回主体之外的非魔法部件 id 集合（空集合 = 无物理浮空/断联）。
     * 魔法部件始终豁免。
     */
    public static java.util.Set<String> physicalFloatingPartIds(List<PartState> parts, double tolerance) {
        java.util.Set<String> out = new java.util.HashSet<>();
        if (parts == null || parts.size() <= 1) {
            return out;
        }
        double tol = Math.max(0.0, tolerance);
        // 刀鞘（docs/60 M4）参与物理接触连通（可作桥梁）但自身从不判浮空
        List<PartState> solid = new java.util.ArrayList<>();
        for (PartState p : parts) {
            if (!p.allowFloating()) {
                solid.add(p);
            }
        }
        if (solid.size() <= 1) {
            return out;
        }
        int n = solid.size();
        boolean[][] adj = new boolean[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                if (nearEnough(solid.get(i), solid.get(j), tol)) {
                    adj[i][j] = true;
                    adj[j][i] = true;
                }
            }
        }
        int root = -1;
        boolean found = false;
        for (String preferred : new String[]{"grip", "handle"}) {
            for (int i = 0; i < n && !found; i++) {
                if (preferred.equals(solid.get(i).slot())
                        && !com.morrow.glorymod.material.SlotRoles.isSheath(solid.get(i))) {
                    root = i;
                    found = true;
                }
            }
            if (found) {
                break;
            }
        }
        if (root < 0) {
            for (int i = 0; i < n; i++) {
                if (!com.morrow.glorymod.material.SlotRoles.isSheath(solid.get(i))) {
                    root = i;
                    break;
                }
            }
        }
        if (root < 0) {
            return out;
        }
        boolean[] inMain = new boolean[n];
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        inMain[root] = true;
        queue.add(root);
        while (!queue.isEmpty()) {
            int cur = queue.poll();
            for (int nxt = 0; nxt < n; nxt++) {
                if (!inMain[nxt] && adj[cur][nxt]) {
                    inMain[nxt] = true;
                    queue.add(nxt);
                }
            }
        }
        for (int i = 0; i < n; i++) {
            if (!inMain[i] && !com.morrow.glorymod.material.SlotRoles.isSheath(solid.get(i))) {
                out.add(solid.get(i).partId());
            }
        }
        return out;
    }

    /** AABB 近似是否接触（距离 ≤ tolerance）。 */
    public static boolean touches(PartState a, PartState b, double tolerance) {
        return nearEnough(a, b, tolerance);
    }

    private static boolean nearEnough(PartState a, PartState b, double tolerance) {
        float[] sa = PartSizes.scaledCubeSize(a);
        float[] sb = PartSizes.scaledCubeSize(b);
        TransformData ta = a.transform();
        TransformData tb = b.transform();
        double dx = Math.abs((double) ta.px() - tb.px()) - (sa[0] + sb[0]) / 2.0;
        double dy = Math.abs((double) ta.py() - tb.py()) - (sa[1] + sb[1]) / 2.0;
        double dz = Math.abs((double) ta.pz() - tb.pz()) - (sa[2] + sb[2]) / 2.0;
        return dx <= tolerance && dy <= tolerance && dz <= tolerance;
    }
}
