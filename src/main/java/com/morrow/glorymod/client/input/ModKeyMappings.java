package com.morrow.glorymod.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

/** 客户端按键映射（M6）：默认 V 切换武器形态，玩家可在控制设置中改键。 */
public final class ModKeyMappings {

    public static final String CATEGORY = "key.categories.glory_forge";

    public static final KeyMapping SWITCH_FORM = new KeyMapping(
            "key.glory_forge.switch_form", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, CATEGORY);

    private ModKeyMappings() {
    }
}
