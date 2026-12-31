package com.morrow.glorymod.blueprint;

/** 部件文件路径与其解析结果。路径形如 parts/&lt;partId&gt;.json。 */
public record PartEntry(String path, BlueprintPart part) {
}
