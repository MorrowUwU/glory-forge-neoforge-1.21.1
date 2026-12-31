package com.morrow.glorymod.part;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.PartTemplateDef;

/** 标准方块部件的尺寸（世界格）：模板 defaultCubeSize × transform 缩放。M3 起编辑器/校验器共用。 */
public final class PartSizes {

    private static final float[] FALLBACK = {0.1f, 0.5f, 0.1f};

    private PartSizes() {
    }

    /** @return [x, y, z] 世界尺寸（已乘缩放） */
    public static float[] scaledCubeSize(PartState part) {
        float[] base = templateCubeSize(part);
        TransformData t = part.transform();
        return new float[]{
                Math.max(0.01f, base[0] * Math.abs(t.sx())),
                Math.max(0.01f, base[1] * Math.abs(t.sy())),
                Math.max(0.01f, base[2] * Math.abs(t.sz()))};
    }

    public static float[] templateCubeSize(PartState part) {
        // M8：蓝图网格部件优先使用网格实际包围盒尺寸（随多面体拉伸/顶点编辑/尺寸调整同步更新）
        if (part.meshSize() != null && part.meshSize().size() == 3) {
            return new float[]{
                    Math.max(0.01f, part.meshSize().get(0)),
                    Math.max(0.01f, part.meshSize().get(1)),
                    Math.max(0.01f, part.meshSize().get(2))};
        }
        PartTemplateDef template = GloryData.partTemplate(part.templateId());
        if (template != null && template.defaultCubeSize().size() == 3) {
            return new float[]{
                    Math.max(0.01f, template.defaultCubeSize().get(0)),
                    Math.max(0.01f, template.defaultCubeSize().get(1)),
                    Math.max(0.01f, template.defaultCubeSize().get(2))};
        }
        return FALLBACK.clone();
    }
}
