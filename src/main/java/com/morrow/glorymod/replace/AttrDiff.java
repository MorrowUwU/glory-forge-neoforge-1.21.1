package com.morrow.glorymod.replace;

/** 单条属性对比（替换前 → 替换后）。数值由 AttributeResolver 结算（已四舍五入到 3 位）。 */
public record AttrDiff(String attribute, double before, double after, double delta) {
}
