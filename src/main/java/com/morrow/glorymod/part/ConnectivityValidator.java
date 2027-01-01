package com.morrow.glorymod.part;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 部件连接图校验：非魔法部件（allowFloating=false）必须全部连通；魔法部件豁免（不要求入图、不参与“必须被连到”）。
 */
public final class ConnectivityValidator {

    private ConnectivityValidator() {
    }

    public static boolean isConnected(List<PartState> parts) {
        // 非魔法部件集合；刀鞘（docs/60 M4）自身不要求被连通，但可作为连接桥梁（如刃与握柄都连到鞘上）
        Set<String> required = new HashSet<>();
        Set<String> nodes = new HashSet<>();
        for (PartState part : parts) {
            if (part.allowFloating()) {
                continue;
            }
            nodes.add(part.partId());
            if (!com.morrow.glorymod.material.SlotRoles.isSheath(part)) {
                required.add(part.partId());
            }
        }
        if (required.size() <= 1) {
            return true;
        }

        // 无向邻接表（节点含非魔法部件与刀鞘，鞘可传递连通）
        Map<String, Set<String>> adj = new HashMap<>();
        for (String id : nodes) {
            adj.put(id, new HashSet<>());
        }
        for (PartState part : parts) {
            if (part.allowFloating()) {
                continue;
            }
            for (PartLink link : part.links()) {
                if (nodes.contains(link.toPart()) && !part.partId().equals(link.toPart())) {
                    adj.get(part.partId()).add(link.toPart());
                    adj.get(link.toPart()).add(part.partId());
                }
            }
        }

        String start = required.iterator().next();
        Set<String> visited = new HashSet<>();
        Deque<String> stack = new ArrayDeque<>();
        stack.push(start);
        visited.add(start);
        while (!stack.isEmpty()) {
            String cur = stack.pop();
            for (String next : adj.getOrDefault(cur, Set.of())) {
                if (visited.add(next)) {
                    stack.push(next);
                }
            }
        }
        for (String req : required) {
            if (!visited.contains(req)) {
                return false;
            }
        }
        return true;
    }

    /** 返回未连通的非魔法部件 id（调试用）。 */
    public static List<String> disconnectedParts(List<PartState> parts) {
        if (isConnected(parts)) {
            return List.of();
        }
        // 简化：返回所有没有任何连接的魔法豁免之外部件中连通分量不到全体的代表（仅用于日志）
        List<String> out = new ArrayList<>();
        for (PartState p : parts) {
            if (!p.allowFloating() && p.links().isEmpty() && parts.size() > 1) {
                out.add(p.partId());
            }
        }
        return out;
    }
}
