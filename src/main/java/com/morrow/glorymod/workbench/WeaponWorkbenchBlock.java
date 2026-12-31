package com.morrow.glorymod.workbench;

import com.lowdragmc.lowdraglib2.gui.factory.BlockUIMenuType;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.mojang.serialization.MapCodec;
import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.client.ui.WorkbenchUI;
import net.minecraft.network.chat.Component;
import com.morrow.glorymod.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 工作方块（银武工作台）。
 *
 * <p>重要（已核对 LDLib2 2.2.52 字节码）：{@code BlockUIMenuType.openUI(player, pos)} 要求
 * <b>Block</b> 实现 {@code BlockUIMenuType.BlockUI}（不是 BlockEntity）。UI 本身由 BlockEntity 实现
 * {@code IContainerUIHolder#createUI} 提供，Block 只做转调。</p>
 */
public class WeaponWorkbenchBlock extends BaseEntityBlock implements BlockUIMenuType.BlockUI {

    public static final MapCodec<WeaponWorkbenchBlock> CODEC = simpleCodec(WeaponWorkbenchBlock::new);

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape BASE = Shapes.or(box(0, 9, 0, 16, 11, 16), box(.5, 0, .5, 15.5, 9, 15.5));
    private static final VoxelShape FORGE_X = Shapes.or(BASE, box(1, 11, 4, 16, 16, 12));
    private static final VoxelShape FORGE_Z = Shapes.or(BASE, box(4, 11, 1, 12, 16, 16));
    private static final VoxelShape BOARD = Shapes.or(BASE, box(1, 11, 1, 15, 14, 12));
    private static final VoxelShape[] SHAPES = {
            Shapes.or(BOARD, box(1, 14, 7, 14, 16, 12)),
            Shapes.or(BASE, box(4, 11, 1, 15, 14, 15), box(4, 14, 1, 9, 16, 14)),
            Shapes.or(BASE, box(1, 11, 4, 15, 14, 15), box(2, 14, 4, 15, 16, 9)),
            Shapes.or(BASE, box(1, 11, 1, 12, 14, 15), box(7, 14, 2, 12, 16, 15))
    };

    public WeaponWorkbenchBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite());
    }
    @Override protected BlockState rotate(BlockState state, Rotation r) { return state.setValue(FACING, r.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state, Mirror m) { return rotate(state, m.getRotation(state.getValue(FACING))); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction d = state.getValue(FACING);
        if (this instanceof BlueprintTableBlock) return SHAPES[(d.get2DDataValue()+2)%4];
        return d.getAxis() == Direction.Axis.Z ? FORGE_X : FORGE_Z;
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? createTickerHelper(type, com.morrow.glorymod.registry.ModBlockEntities.WEAPON_WORKBENCH.get(),
                (world, pos, current, be) -> BenchEffects.tick(be)) : null;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WeaponWorkbenchBlockEntity(pos, state);
    }

    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state,
            Level level, BlockPos pos, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hitResult) {
        boolean drafting = this instanceof BlueprintTableBlock;
        boolean print = drafting && stack.is(Items.PAPER);
        boolean load = !drafting && stack.is(ModItems.WEAPON_BLUEPRINT.get());
        if (print || load) {
            if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof WeaponWorkbenchBlockEntity be) {
                if (print) PaperPlans.print(sp, be, stack);
                else PaperPlans.load(sp, be, stack);
            }
            return net.minecraft.world.ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // 绘制台始终进入建模编辑；锻造台手持银武需潜行(Shift)右键才进入精修界面（与铁砧入口一致）。
        if (drafting) {
            openEditor(level, pos, player);
            return net.minecraft.world.ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (stack.getItem() instanceof com.morrow.glorymod.weapon.ModularWeaponItem) {
            // 手持银武右键工作台：直接按工作台正常打开（潜行 = 进入精修页）；操作提示不再在这里弹出，
            // 精修入口提示只保留在原版铁砧（AnvilRefineEvents）。
            openEditor(level, pos, player);
            return net.minecraft.world.ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        openEditor(level, pos, player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected void onRemove(BlockState state,Level level,BlockPos pos,BlockState next,boolean moving){
        if(!state.is(next.getBlock())&&!level.isClientSide&&level.getBlockEntity(pos) instanceof WeaponWorkbenchBlockEntity be&&!be.workpiece().isEmpty()){
            var drop=be.workpiece();be.setWorkpiece(net.minecraft.world.item.ItemStack.EMPTY,null);popResource(level,pos,drop);
        }
        super.onRemove(state,level,pos,next,moving);
    }
    private static void openEditor(Level level, BlockPos pos, Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        if (!(level.getBlockEntity(pos) instanceof WeaponWorkbenchBlockEntity workbench)) {
            serverPlayer.sendSystemMessage(Component.translatable("bench.glory_forge.unavailable"));
            return;
        }
        if(!workbench.accessible(player)){player.displayClientMessage(Component.literal("台上有其他玩家尚未取走的武器"),true);return;}
        workbench.prepareForOpen(serverPlayer);
        var previousMenu = serverPlayer.containerMenu;
        try {
            if (!BlockUIMenuType.openUI(serverPlayer, pos)) {
                serverPlayer.sendSystemMessage(Component.translatable("bench.glory_forge.unavailable"));
            }
        } catch (RuntimeException | LinkageError failure) {
            GloryForge.LOGGER.error("[工作台] 服务端打开菜单失败：{}，位置 {}", workbench.getBlockState(), pos, failure);
            if (serverPlayer.containerMenu != previousMenu && serverPlayer.containerMenu != serverPlayer.inventoryMenu) {
                serverPlayer.closeContainer();
            }
            serverPlayer.sendSystemMessage(Component.translatable("bench.glory_forge.open_error", failure.getClass().getSimpleName()));
        }
    }

    /** BlockUI 的入口：把 UI 构建委托给 BlockEntity（服务端/客户端都会走这里）。 */
    @Override
    public ModularUI createUI(BlockUIMenuType.BlockUIHolder holder) {
        if (holder.player.level().getBlockEntity(holder.pos) instanceof WeaponWorkbenchBlockEntity workbench) {
            return workbench.createUI(holder.player);
        }
        return WorkbenchUI.fallback(holder.player);
    }
}
