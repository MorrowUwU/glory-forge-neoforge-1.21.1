package com.morrow.glorymod.part;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 部件树哈希（会话 ↔ 物品关联键）：对结构的规范化表示做 FNV-1a 64 位哈希。
 * 不含打磨/形态/revision；变换量化到 0.001，避免浮点抖动。
 */
public final class PartTreeHash {

    private PartTreeHash() {
    }

    public static long of(List<PartState> parts) {
        List<PartState> sorted = new ArrayList<>(parts);
        sorted.sort(Comparator.comparing(PartState::partId));

        StringBuilder sb = new StringBuilder();
        for (PartState p : sorted) {
            sb.append(p.partId()).append('|')
                    .append(p.slot()).append('|')
                    .append(p.templateId()).append('|')
                    .append(p.meshId()).append('|')
                    .append(p.budgetMb()).append('|')
                    .append(p.allowFloating()).append('|');
            List<String> fills = new ArrayList<>();
            for (MaterialFill f : p.fills()) {
                fills.add(f.materialId() + ":" + f.volumeMb() + ":" + (f.group() == null ? "" : f.group()));
            }
            fills.sort(String::compareTo);
            sb.append(String.join(",", fills)).append('|');
            List<String> links = new ArrayList<>();
            for (PartLink l : p.links()) {
                links.add(l.port() + ">" + l.toPart() + ">" + l.toPort());
            }
            links.sort(String::compareTo);
            sb.append(String.join(",", links)).append('|');
            TransformData t = p.transform();
            sb.append(q(t.px())).append(',').append(q(t.py())).append(',').append(q(t.pz())).append(',')
                    .append(q(t.qx())).append(',').append(q(t.qy())).append(',').append(q(t.qz())).append(',').append(q(t.qw())).append(',')
                    .append(q(t.sx())).append(',').append(q(t.sy())).append(',').append(q(t.sz()))
                    .append(';');
        }
        return fnv1a64(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String q(float v) {
        long n = Math.round(v * 1000.0);
        return Long.toString(n);
    }

    private static long fnv1a64(byte[] bytes) {
        long hash = 0xcbf29ce484222325L;
        for (byte b : bytes) {
            hash ^= (b & 0xffL);
            hash *= 0x100000001b3L;
        }
        return hash;
    }

    /** 调试用十六进制表示。 */
    public static String hex(long hash) {
        return String.format(Locale.ROOT, "%016x", hash);
    }
}
