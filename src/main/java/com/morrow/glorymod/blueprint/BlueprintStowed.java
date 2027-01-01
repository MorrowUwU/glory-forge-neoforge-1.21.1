package com.morrow.glorymod.blueprint;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.morrow.glorymod.part.TransformData;
import java.util.List;

/**
 * 入鞘展示（docs/60 M4）：蓝图可选的收刀挂点与相对姿态。
 *
 * <p>{@code anchor} 挂点：{@code waist_left}（左腰）、{@code waist_right}（右腰）、{@code back}（背后）；
 * {@code transform} 为「武器空间 → 身体挂点」的相对姿态（默认 = 武器竖直、柄朝上），编辑器可调平移/旋转。
 * 缺省（蓝图无 stowed 或为空）表示武器不入鞘展示，旧蓝图行为不变。</p>
 */
public record BlueprintStowed(String anchor, TransformData transform) {

    public static final String WAIST_LEFT = "waist_left";
    public static final String WAIST_RIGHT = "waist_right";
    public static final String BACK = "back";
    public static final List<String> ANCHORS = List.of(WAIST_LEFT, WAIST_RIGHT, BACK);

    public BlueprintStowed {
        anchor = normalizeAnchor(anchor);
        transform = TransformData.isValid(transform) ? transform : TransformData.IDENTITY;
    }

    public static String normalizeAnchor(String raw) {
        return raw != null && ANCHORS.contains(raw) ? raw : WAIST_LEFT;
    }

    public static String label(String anchor) {
        return switch (normalizeAnchor(anchor)) {
            case WAIST_RIGHT -> "右腰";
            case BACK -> "背后";
            default -> "左腰";
        };
    }

    public String nextAnchor() {
        int i = ANCHORS.indexOf(normalizeAnchor(anchor));
        return ANCHORS.get((i + 1) % ANCHORS.size());
    }

    public static final Codec<BlueprintStowed> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.optionalFieldOf("anchor", WAIST_LEFT).forGetter(BlueprintStowed::anchor),
            TransformData.CODEC.optionalFieldOf("transform", TransformData.IDENTITY).forGetter(BlueprintStowed::transform)
    ).apply(instance, BlueprintStowed::new));
}
