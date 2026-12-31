package com.morrow.glorymod.client.ui;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.texture.ColorBorderTexture;
import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.math.Size;
import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

/** 两端均保留 LDLib2 容器；只有客户端需要构建编辑器。 */
public final class WorkbenchUI {
    public static final float MAX_WIDTH = 880f;
    public static final float MAX_HEIGHT = 560f;

    private WorkbenchUI() {}

    public static ModularUI create(WeaponWorkbenchBlockEntity workbench, Player player) {
        if (!player.level().isClientSide()) {
            // 此菜单没有同步槽位，操作仍由服务端通过容器持有者校验。
            return ModularUI.of(UI.of(new UIElement()), player);
        }
        try {
            UIElement root = new UIElement();
            root.layout(l -> {
                l.width(MAX_WIDTH);
                l.height(MAX_HEIGHT);
                l.minWidth(0f);
                l.minHeight(0f);
                l.flexDirection(FlexDirection.COLUMN);
                l.paddingAll(6f);
                l.gapRow(5f);
            });
            root.style(s -> s.backgroundTexture(new ColorRectTexture(0xFFDCD1BB))
                    .overlay(new ColorBorderTexture(2, 0xFF8B5E2A)));
            return ClientWorkbenchUI.create(root, workbench, player);
        } catch (RuntimeException | LinkageError failure) {
            GloryForge.LOGGER.error("[工作台] 界面初始化失败：{}", workbench == null ? "铁砧" : workbench.getBlockState(), failure);
            // 不能把构建了一半的控件树交给屏幕，也不能让客户端丢掉服务端已打开的容器。
            return unavailable(player, Component.translatable("bench.glory_forge.open_error", failure.getClass().getSimpleName()));
        }
    }

    static ModularUI finish(UIElement root, Player player) {
        return ModularUI.of(UI.of(root, screen -> Size.of(
                Math.round(fitSize(screen.getWidth(), MAX_WIDTH)),
                Math.round(fitSize(screen.getHeight(), MAX_HEIGHT)))), player);
    }

    public static float fitSize(int screenPx, float maxPx) {
        float avail = Math.max(64f, screenPx - 6f);
        return Math.min(maxPx, Math.min(avail, screenPx));
    }

    public static ModularUI createAnvilRefine(Player player) {
        return create(null, player);
    }

    public static ModularUI fallback(Player player) {
        return unavailable(player, Component.translatable("bench.glory_forge.unavailable"));
    }

    private static ModularUI unavailable(Player player, Component reason) {
        UIElement root = new UIElement();
        root.layout(l -> l.width(248f).height(52f).paddingAll(8f).gapRow(5f));
        root.style(s -> s.backgroundTexture(new ColorRectTexture(0xFF2C2219))
                .overlay(new ColorBorderTexture(1, 0xFFB0803C)));
        Label title = new Label();
        title.setText(reason);
        title.textStyle(t -> t.textColor(0xFFFFD98A));
        Label hint = new Label();
        hint.setText(Component.translatable("bench.glory_forge.error_hint"));
        hint.textStyle(t -> t.textColor(0xFFF2E6CC));
        root.addChildren(title, hint);
        return ModularUI.of(UI.of(root), player);
    }
}
