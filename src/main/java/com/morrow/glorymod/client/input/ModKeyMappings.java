package com.morrow.glorymod.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

/** 客户端按键映射（M6）：默认 V 切换武器形态；默认 R 对打刀收刀/拔刀开关（docs/67），玩家可在控制设置中改键。 */
public final class ModKeyMappings {

    public static final String CATEGORY = "key.categories.glory_forge";

    public static final KeyMapping SWITCH_FORM = new KeyMapping(
            "key.glory_forge.switch_form", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, CATEGORY);

    public static final KeyMapping SHEATH_TOGGLE = new KeyMapping(
            "key.glory_forge.sheath_toggle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);

    private ModKeyMappings() {
    }
}
