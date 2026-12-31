package com.morrow.glorymod.workbench;

import com.lowdragmc.lowdraglib2.gui.factory.PlayerUIMenuType;
import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.weapon.ModularWeaponItem;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** 手持成品银武 + 潜行(Shift)右键原版铁砧：拦截铁砧原生修复菜单，打开锁外形的打磨/镶嵌/铭文精修界面。 */
@EventBusSubscriber(modid = GloryForge.MODID)
public final class AnvilRefineEvents {
    public static final ResourceLocation ANVIL_REFINE_ID =
            ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "anvil_refine");

    private AnvilRefineEvents() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof AnvilBlock)) {
            return;
        }
        Player player = event.getEntity();
        net.minecraft.world.item.ItemStack held = player.getItemInHand(event.getHand());
        if (!(held.getItem() instanceof ModularWeaponItem)) {
            return; // 非银武保持原版铁砧修复功能
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            // 精修界面只由「手持银武 + 潜行(Shift) + 右键」打开，避免误触把原版铁砧入口顶掉
            if (player.isShiftKeyDown()) {
                PlayerUIMenuType.openUI(sp, ANVIL_REFINE_ID);
            } else {
                sp.displayClientMessage(net.minecraft.network.chat.Component.literal("潜行右键铁砧可精修银武"), true);
            }
        }
    }
}
