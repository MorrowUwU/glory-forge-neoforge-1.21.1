package com.morrow.glorymod.client.ui;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.registry.ModItems;
import com.morrow.glorymod.weapon.ModularWeaponItem;
import com.morrow.glorymod.workbench.BlueprintTableBlock;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/** 准星说明独立绘制，避免覆盖快捷栏上方的出图、失败等消息。 */
@EventBusSubscriber(modid = GloryForge.MODID, value = Dist.CLIENT)
public final class BenchHints {
    private BenchHints() {}

    @SubscribeEvent
    public static void draw(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null || mc.options.hideGui
                || mc.player.isSpectator() || mc.getDebugOverlay().showDebugScreen()
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || !(mc.level.getBlockEntity(hit.getBlockPos()) instanceof WeaponWorkbenchBlockEntity be)) return;
        var held = mc.player.getMainHandItem();
        boolean drawing = be.getBlockState().getBlock() instanceof BlueprintTableBlock;
        boolean empty = be.session().blueprint().isEmpty();
        String action;
        if (drawing) {
            action = !held.is(Items.PAPER) ? "draw" : empty ? "starter" : "print";
        } else if (held.is(ModItems.WEAPON_BLUEPRINT.get())) {
            action = empty ? "load" : "replace";
        } else if (held.getItem() instanceof ModularWeaponItem) {
            // 手持银武时不显示准星提示：精修入口提示只在原版铁砧，武器工作台不再提示潜行精修
            return;
        } else {
            action = empty ? "select" : "assemble";
        }
        var graphics = event.getGuiGraphics();
        int x = graphics.guiWidth() / 2;
        int y = graphics.guiHeight() / 2 + 14;
        // 复古铜金主题（docs/21）：深棕底 + 铜边 + 暖金字，与工作台其他界面统一
        int accent = drawing ? 0xFFE0A84C : 0xFFFFD98A;
        int bg = 0xE6241B13;
        int frame = 0xFF8B5E2A;
        var title = be.getBlockState().getBlock().getName();
        var hint = Component.translatable("bench.glory_forge.hint." + action);
        int w = Math.max(mc.font.width(title), mc.font.width(hint)) / 2 + 8;
        graphics.fill(x - w - 1, y - 1, x + w + 1, y + 28, frame);
        graphics.fill(x - w, y, x + w, y + 27, bg);
        graphics.fill(x - w, y, x - w + 2, y + 27, accent);
        graphics.drawCenteredString(mc.font, title, x + 1, y + 4, 0xFFFFD98A);
        graphics.drawCenteredString(mc.font, hint, x + 1, y + 15, 0xFFF2E6CC);
    }
}
