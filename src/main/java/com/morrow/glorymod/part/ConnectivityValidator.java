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
        // 非魔法部件集合
        Set<String> required = new HashSet<>();
        Map<String, PartState> byId = new HashMap<>();
        for (PartState part : parts) {
            byId.put(part.partId(), part);
            if (!part.allowFloating()) {
                required.add(part.partId());
            }
        }
        if (required.size() <= 1) {
            return true;
        }

        // 无向邻接表（只考虑两端都在 required 的边）
        Map<String, Set<String>> adj = new HashMap<>();
        for (String id : required) {
            adj.put(id, new HashSet<>());
        }
        for (PartState part : parts) {
            if (part.allowFloating()) {
                continue;
            }
            for (PartLink link : part.links()) {
                if (required.contains(link.toPart())) {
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
        return visited.size() == required.size();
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
