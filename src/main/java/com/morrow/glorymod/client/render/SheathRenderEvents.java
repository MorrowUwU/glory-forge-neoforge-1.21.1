package com.morrow.glorymod.client.render;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.weapon.SheathState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;

/**
 * 入鞘打刀的第一人称隐藏（docs/67 修订）：武器本体已由 {@link WeaponBlueprintRenderer} 不绘制，
 * 但原版第一人称仍会画“手持物品”抬起的空手臂；这里取消主手 RenderHandEvent，避免入鞘时手部仍有抬高持物动作。
 */
@EventBusSubscriber(modid = GloryForge.MODID, value = Dist.CLIENT)
public final class SheathRenderEvents {

    private SheathRenderEvents() {
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        ItemStack stack = event.getItemStack();
        if (SheathState.requiresSheath(stack) && !SheathState.isDrawn(stack)) {
            event.setCanceled(true);
            if (WeaponRenderProbe.ENABLED) {
                WeaponRenderProbe.firstPersonHandCanceled();
            }
        }
    }
}
