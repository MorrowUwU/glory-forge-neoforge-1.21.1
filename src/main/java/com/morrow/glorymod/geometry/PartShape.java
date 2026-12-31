package com.morrow.glorymod.geometry;

/**
 * 新建部件可选的网格形状（类似 Blockbench 的基础几何体）。
 *
 * <p>除 {@link #CUBE} 外，其余形状都按参数直接生成确定网格，体积预算由几何自动计算，不再由玩家填写初始体积。</p>
 */
public enum PartShape {
    CUBE("cube", "方形"),
    BEVELED_CUBE("beveled_cube", "斜角方形"),
    PYRAMID("pyramid", "棱锥"),
    PLANE("plane", "平面"),
    CIRCLE("circle", "圆形"),
    CYLINDER("cylinder", "圆柱"),
    TUBE("tube", "圆筒"),
    CONE("cone", "圆锥"),
    SPHERE("sphere", "球形"),
    TORUS("torus", "圆环");

    private final String id;
    private final String label;

    PartShape(String id, String label) {
        this.id = id;
        this.label = label;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    /** 未知/空 id 回退为 {@link #CUBE}（兼容旧客户端的 add_part 请求）。 */
    public static PartShape fromId(String id) {
        if (id != null) {
            String s = id.trim();
            for (PartShape shape : values()) {
                if (shape.id.equalsIgnoreCase(s) || shape.name().equalsIgnoreCase(s)) {
                    return shape;
                }
            }
        }
        return CUBE;
    }

    @Override
    public String toString() {
        return label;
    }
}
