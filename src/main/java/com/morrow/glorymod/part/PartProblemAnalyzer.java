package com.morrow.glorymod.part;

import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.blueprint.BlueprintPart;
import com.morrow.glorymod.blueprint.BlueprintValidator;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 编辑器 3D 预览“问题部件红色描边”纯函数分析器。
 *
 * <p>返回 partId → 问题代码列表（顺序固定）：</p>
 * <ul>
 *   <li>{@code OVERLAP}：与其他部件 AABB 重叠比例超过组装阈值（双方都标红）；</li>
 *   <li>{@code DISCONNECTED}：非 allowFloating 部件未与主连通分量相连（隔离/断连部件标红）；</li>
 *   <li>{@code BLUEPRINT}：蓝图结构校验 ERROR 指向该部件，或 transform 数值非法；</li>
 *   <li>{@code NO_MATERIAL}：该部件尚未填充任何材料（无法成型）。</li>
 * </ul>
 */
public final class PartProblemAnalyzer {

    public static final String OVERLAP = "OVERLAP";
    public static final String DISCONNECTED = "DISCONNECTED";
    public static final String BLUEPRINT = "BLUEPRINT";
    public static final String NO_MATERIAL = "NO_MATERIAL";
    public static final String FLOATING = "FLOATING";

    /** 红色错误描边代码：重叠 / 蓝图校验错误或非法变换 / 未填充材料。 */
    public static boolean isRedCode(String code) {
        return OVERLAP.equals(code) || BLUEPRINT.equals(code) || NO_MATERIAL.equals(code);
    }

    /** 黄色未正确连接描边代码：连接图断连 DISCONNECTED 或物理浮空 FLOATING。 */
    public static boolean isYellowCode(String code) {
        return DISCONNECTED.equals(code) || FLOATING.equals(code);
    }

    public static boolean hasRedIssue(List<String> codes) {
        if (codes == null) return false;
        for (String c : codes) if (isRedCode(c)) return true;
        return false;
    }

    public static boolean hasYellowIssue(List<String> codes) {
        if (codes == null) return false;
        for (String c : codes) if (isYellowCode(c)) return true;
        return false;
    }

    /**
     * 按当前页面过滤问题代码：蓝图绘制台（designPage=true）只做设计与蓝图校验、不要求填充材料，
     * 因此 {@link #NO_MATERIAL} 不参与 3D 红框描边与「红/黄」诊断计数，与「蓝图检查」弹窗保持一致；
     * 锻造组装/精修页（designPage=false）仍按原规则检查材料。
     */
    public static List<String> forPage(List<String> codes, boolean designPage) {
        if (codes == null || codes.isEmpty()) return List.of();
        if (!designPage) return codes;
        List<String> out = new ArrayList<>(codes.size());
        for (String c : codes) {
            if (!NO_MATERIAL.equals(c)) out.add(c);
        }
        return out;
    }

    private PartProblemAnalyzer() {
    }

    public static Map<String, List<String>> analyze(List<PartState> parts, Blueprint bp,
                                                    double overlapThreshold) {
        return analyze(parts, bp, overlapThreshold, 0.05d);
    }

    public static Map<String, List<String>> analyze(List<PartState> parts, Blueprint bp,
                                                    double overlapThreshold,
                                                    double floatingTolerance) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        if (parts == null) {
            return out;
        }
        Map<String, List<String>> mutable = new LinkedHashMap<>();
        for (PartState p : parts) {
            mutable.put(p.partId(), new ArrayList<>());
        }

        // 1. 重叠（标出所有超过阈值的对）
        for (int i = 0; i < parts.size(); i++) {
            for (int j = i + 1; j < parts.size(); j++) {
                PartState a = parts.get(i);
                PartState b = parts.get(j);
                if (com.morrow.glorymod.material.SlotRoles.isSheath(a) || com.morrow.glorymod.material.SlotRoles.isSheath(b)) {
                    continue;
                }
                if (OverlapValidator.overlapRatio(a, b) > overlapThreshold + 1e-9) {
                    add(mutable, a.partId(), OVERLAP);
                    add(mutable, b.partId(), OVERLAP);
                }
            }
        }

        // 2. 非魔法部件连通分量：以 grip（握柄核心部件）所在分量为主体，无 grip 时取最大连通分量，其余分量中的非魔法部件标红
        List<Set<String>> comps = componentsOfRequired(parts);
        if (comps.size() > 1) {
            Set<String> gripIds = new HashSet<>();
            for (PartState p : parts) {
                if (!p.allowFloating() && "grip".equals(p.slot())) {
                    gripIds.add(p.partId());
                }
                if (!p.allowFloating() && gripIds.isEmpty() && "handle".equals(p.slot())) {
                    gripIds.add(p.partId());
                }
            }
            Set<String> mainComp = null;
            if (!gripIds.isEmpty()) {
                for (Set<String> c : comps) {
                    for (String gid : gripIds) {
                        if (c.contains(gid)) {
                            mainComp = c;
                            break;
                        }
                    }
                    if (mainComp != null) {
                        break;
                    }
                }
            }
            if (mainComp == null) {
                mainComp = comps.get(0);
                for (int i = 1; i < comps.size(); i++) {
                    if (comps.get(i).size() > mainComp.size()) {
                        mainComp = comps.get(i);
                    }
                }
            }
            for (Set<String> c : comps) {
                if (c != mainComp) {
                    for (String id : c) {
                        PartState pp = null;
                        for (PartState cand : parts) {
                            if (cand.partId().equals(id)) {
                                pp = cand;
                                break;
                            }
                        }
                        if (!com.morrow.glorymod.material.SlotRoles.isSheath(pp)) {
                            add(mutable, id, DISCONNECTED);
                        }
                    }
                }
            }
        }

        // 2b. 物理浮空/未与主体接触的部件（非魔法部件未处于同一物理接触分量）
        for (String fid : com.morrow.glorymod.form.FloatingCheck.physicalFloatingPartIds(parts, floatingTolerance)) {
            add(mutable, fid, FLOATING);
        }

        // 3. 蓝图 ERROR（通过 PartEntry.path() 精确映射回 partId）与非法 transform
        if (bp != null) {
            Map<String, String> pathToId = new HashMap<>();
            for (var entry : bp.parts()) {
                pathToId.put(entry.path(), entry.part().id());
            }
            try {
                BlueprintValidator.Result vr = BlueprintValidator.validate(bp);
                for (BlueprintValidator.Issue issue : vr.issues()) {
                    if (issue.severity() == BlueprintValidator.Severity.ERROR) {
                        String pid = pathToId.get(issue.location());
                        if (pid != null && mutable.containsKey(pid)) {
                            add(mutable, pid, BLUEPRINT);
                        }
                    }
                }
            } catch (Throwable ignored) {
                // 蓝图校验异常不影响其他标红
            }
        }
        for (PartState p : parts) {
            if (!TransformData.isValid(p.transform())) {
                add(mutable, p.partId(), BLUEPRINT);
            }
            if (p.filledMb() <= 0) {
                add(mutable, p.partId(), NO_MATERIAL);
            }
        }

        for (Map.Entry<String, List<String>> e : mutable.entrySet()) {
            if (!e.getValue().isEmpty()) {
                out.put(e.getKey(), List.copyOf(e.getValue()));
            }
        }
        return out;
    }

    private static void add(Map<String, List<String>> map, String partId, String code) {
        List<String> list = map.get(partId);
        if (list != null && !list.contains(code)) {
            list.add(code);
        }
    }

    /** 计算非 allowFloating 部件的无向连通分量列表（按部件出现顺序返回，首个分量为含首个非魔法部件的分量）。 */
    private static List<Set<String>> componentsOfRequired(List<PartState> parts) {
        List<String> order = new ArrayList<>();
        Set<String> required = new HashSet<>();
        Set<String> nodes = new HashSet<>();
        List<String> sheathIds = new ArrayList<>();
        for (PartState p : parts) {
            if (p.allowFloating()) {
                continue;
            }
            nodes.add(p.partId());
            if (com.morrow.glorymod.material.SlotRoles.isSheath(p)) {
                sheathIds.add(p.partId());
            } else {
                required.add(p.partId());
                order.add(p.partId());
            }
        }
        // 刀鞘可作为连通桥梁但自身不属于必须连通部件（docs/60 M4）
        order.addAll(sheathIds);
        Map<String, Set<String>> adj = new HashMap<>();
        for (String id : nodes) {
            adj.put(id, new HashSet<>());
        }
        for (PartState p : parts) {
            if (p.allowFloating()) {
                continue;
            }
            for (PartLink l : p.links()) {
                if (nodes.contains(l.toPart()) && !p.partId().equals(l.toPart())) {
                    adj.get(p.partId()).add(l.toPart());
                    adj.get(l.toPart()).add(p.partId());
                }
            }
        }
        List<Set<String>> comps = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        for (String start : order) {
            if (visited.contains(start)) {
                continue;
            }
            Set<String> comp = new HashSet<>();
            Deque<String> q = new ArrayDeque<>();
            q.add(start);
            visited.add(start);
            while (!q.isEmpty()) {
                String cur = q.poll();
                comp.add(cur);
                for (String next : adj.getOrDefault(cur, Set.of())) {
                    if (visited.add(next)) {
                        q.add(next);
                    }
                }
            }
            comps.add(comp);
        }
        return comps;
    }
}
