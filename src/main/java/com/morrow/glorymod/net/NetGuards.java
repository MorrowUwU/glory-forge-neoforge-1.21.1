package com.morrow.glorymod.net;

import com.lowdragmc.lowdraglib2.gui.factory.BlockUIMenuType;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import net.minecraft.server.level.ServerPlayer;

/** C2S 统一守卫：必须是 LDLib2 容器菜单打开的工作台 + 距离合法 + 令牌桶限速。 */
public final class NetGuards {

    private NetGuards() {
    }

    /** @return 通过校验返回工作台 BE，否则 null（调用方直接 return） */
    public static WeaponWorkbenchBlockEntity workbench(ServerPlayer player) {
        if (!(player.containerMenu instanceof ModularUIContainerMenu menu)) {
            return null;
        }
        if (!(menu.uiHolder instanceof BlockUIMenuType.BlockUIHolder holder)) {
            return null;
        }
        if (!(holder.player.level().getBlockEntity(holder.pos) instanceof WeaponWorkbenchBlockEntity workbench)) {
            return null;
        }
        if (!workbench.isStillValid(player)) {
            return null;
        }
        if (!RateLimiter.tryAcquire(player)) {
            return null;
        }
        return workbench;
    }

    /** 成品精修包守卫：允许在武器工作台/锻造台容器或原版铁砧打开的 PlayerUIMenuType 精修容器中操作（且通过限速）。 */
    public static boolean refineAllowed(ServerPlayer player) {
        if (!(player.containerMenu instanceof ModularUIContainerMenu menu)) {
            return false;
        }
        if (menu.uiHolder instanceof BlockUIMenuType.BlockUIHolder bh) {
            if (!(bh.player.level().getBlockEntity(bh.pos) instanceof WeaponWorkbenchBlockEntity wb)
                    || !wb.isStillValid(player)) {
                return false;
            }
        } else if (!(menu.uiHolder instanceof com.lowdragmc.lowdraglib2.gui.factory.PlayerUIMenuType.PlayerUIHolder)) {
            return false;
        }
        return RateLimiter.tryAcquire(player);
    }
}
