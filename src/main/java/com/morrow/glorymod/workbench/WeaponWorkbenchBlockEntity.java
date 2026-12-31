package com.morrow.glorymod.workbench;

import com.lowdragmc.lowdraglib2.gui.factory.IContainerUIHolder;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.client.ui.WorkbenchUI;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.registry.ModBlockEntities;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 工作台方块实体。
 *
 * <ul>
 *   <li>实现 {@link IContainerUIHolder}：{@link #createUI(Player)} 在服务端与客户端各构建一次 UI
 *       （LDLib2 的 {@code ModularUIContainerMenu} 在两端各自调用它）；客户端专有控件由 {@code WorkbenchUI} 内部按 isClientSide 分发。</li>
 *   <li>会话数据（{@link WorkbenchSession}）存在 BE 里，退出 UI 不丢；通过 update tag 同步到客户端。</li>
 *   <li>写操作全部走 C2S 包（见 {@code C2SUpdatePartTransformPayload}），服务端校验后 setSession → 自动回同步。</li>
 * </ul>
 */
public class WeaponWorkbenchBlockEntity extends BlockEntity implements IContainerUIHolder {

    private static final String TAG_SESSION = "Session";

    private WorkbenchSession session = WorkbenchSession.EMPTY;
    public String craftSave="";
    private net.minecraft.world.item.ItemStack workpiece=net.minecraft.world.item.ItemStack.EMPTY;
    private java.util.UUID smith;
    public net.minecraft.world.item.ItemStack workpiece(){return workpiece;}
    public boolean accessible(Player p){return workpiece.isEmpty()||smith==null||smith.equals(p.getUUID());}
    public void setWorkpiece(net.minecraft.world.item.ItemStack value,Player owner){
        workpiece=value;smith=owner==null?null:owner.getUUID();setChanged();
        if(level!=null&&!level.isClientSide)level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
    }
    public void saveCraft(String data){craftSave=data;setChanged();}

    // 只用于短暂视听反馈，不保存到区块，也不影响组装流程。
    long nextBenchWork;
    int effectAction;
    int effectTick = BenchEffects.DURATION;

    public int effectTick() { return effectTick; }

    @Override
    public boolean triggerEvent(int id, int data) {
        if (id != BenchEffects.EVENT) return super.triggerEvent(id, data);
        BenchEffects.start(this, data);
        return true;
    }

    /** 服务端临时状态：待验证的迷宫挑战（不持久化；过期/重开自动作废）。 */
    private PendingMaze pendingMaze;

    /** 服务端临时状态：进行中的打磨九宫格挑战（不持久化；重开界面/过期即作废，不消耗打磨槽位）。 */
    private PendingPolish pendingPolish;

    /** 服务端临时状态：进行中的部件替换（与迷宫共用 attemptId；不持久化；重开/过期作废，不扣材料）。 */
    private PendingReplace pendingReplace;

    public record PendingMaze(int attemptId, long seed, int faces, long expiresAtTick) {
        public boolean expired(long nowTick) {
            return nowTick > expiresAtTick;
        }
    }

    public record PendingPolish(int attemptId, String partId, long seed, long startTick, long expiresAtTick) {
        public boolean expired(long nowTick) {
            return nowTick > expiresAtTick;
        }
    }

    /**
     * 待提交的替换（迷宫通过后才扣物品、写会话）：
     *
     * @param newPart      已按新模板/预算/新材料填充构造好的替换部件（fills 为待消耗的新材料填充）
     * @param itemId/units 本次替换需从玩家背包消耗的物品与数量
     * @param polishReset  本次替换是否重置打磨（来自 [replace] resetPolish）
     */
    public record PendingReplace(int attemptId, String partId, PartState newPart,
                                 ResourceLocation materialId, String form, ResourceLocation itemId,
                                 int units, boolean polishReset, long expiresAtTick) {
        public boolean expired(long nowTick) {
            return nowTick > expiresAtTick;
        }
    }

    public WeaponWorkbenchBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WEAPON_WORKBENCH.get(), pos, state);
    }

    public WorkbenchSession session() {
        return session;
    }

    /** 替换会话并向客户端广播（仅服务端生效）。 */
    public void setSession(WorkbenchSession newSession) {
        this.session = newSession;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
    }

    /** 打开界面前清理挑战暂存状态，保留玩家的设计和材料计划。 */
    public void prepareForOpen() {
        prepareForOpen(null);
    }

    public void prepareForOpen(Player player) {
        if (level == null || level.isClientSide) {
            return;
        }
        // 兼容旧存档遗留的 MAZE 阶段，不扣材料、不消耗打磨槽位。
        this.pendingPolish = null;
        this.pendingReplace = null;
        this.pendingMaze = null;
        if (session.phase() != WorkbenchSession.Phase.EDITING) {
            setSession(session.withPhase(WorkbenchSession.Phase.EDITING));
        } else {
            setChanged();
        }
        // 蓝图初始应为空（Blender 式从零建模），打开工作台不再自动塞演示部件
    }

    /**
     * 取消进行中的挑战（迷宫/替换迷宫/打磨）。
     *
     * @param attemptId <= 0 表示取消全部匹配类型；> 0 只取消 attemptId 一致的挑战
     * @param clearPolish 是否一并取消打磨挑战
     * @return 是否有挑战被取消或清理了残留的 MAZE 阶段
     */
    public boolean cancelPendingChallenges(int attemptId, boolean clearPolish) {
        boolean changed = false;
        if (pendingMaze != null && (attemptId <= 0 || pendingMaze.attemptId() == attemptId)) {
            pendingMaze = null;
            changed = true;
        }
        if (pendingReplace != null && (attemptId <= 0 || pendingReplace.attemptId() == attemptId)) {
            pendingReplace = null;
            changed = true;
        }
        if (clearPolish && pendingPolish != null && (attemptId <= 0 || pendingPolish.attemptId() == attemptId)) {
            pendingPolish = null;
            changed = true;
        }
        if (session.phase() == WorkbenchSession.Phase.MAZE && pendingMaze == null && pendingReplace == null) {
            setSession(session.withPhase(WorkbenchSession.Phase.EDITING));
            return true;
        }
        if (changed) {
            setChanged();
        }
        return changed;
    }

    public PendingMaze pendingMaze() {
        return pendingMaze;
    }

    public void setPendingMaze(PendingMaze pendingMaze) {
        this.pendingMaze = pendingMaze;
    }

    public PendingReplace pendingReplace() {
        return pendingReplace;
    }

    public void setPendingReplace(PendingReplace pendingReplace) {
        this.pendingReplace = pendingReplace;
    }

    /**
     * 清理过期的迷宫/替换暂存状态（M5：替换与迷宫成对存在）；若会话停在 MAZE 则回到 EDITING。
     * 返回清理后的会话。
     */
    public WorkbenchSession clearExpiredPending(long nowTick) {
        PendingMaze maze = this.pendingMaze;
        PendingReplace replace = this.pendingReplace;
        boolean expired = (maze != null && maze.expired(nowTick)) || (replace != null && replace.expired(nowTick))
                || (session.phase() == WorkbenchSession.Phase.MAZE && maze == null && replace == null);
        if (expired) {
            this.pendingMaze = null;
            this.pendingReplace = null;
            if (session.phase() == WorkbenchSession.Phase.MAZE) {
                setSession(session.withPhase(WorkbenchSession.Phase.EDITING));
            }
        }
        return session;
    }

    public PendingPolish pendingPolish() {
        return pendingPolish;
    }

    public void setPendingPolish(PendingPolish pendingPolish) {
        this.pendingPolish = pendingPolish;
    }

    /**
     * 服务端：更新某部件 transform（找不到部件返回 false）。
     * M7 加固：partId 长度受限；仅 EDITING 且无进行中的迷宫/替换/打磨挑战时允许（防止动画/挑战期间篡改部件树）。
     */
    public boolean updatePartTransform(String partId, TransformData transform) {
        if (partId == null || partId.isEmpty() || partId.length() > 64) {
            return false;
        }
        if (session.phase() != WorkbenchSession.Phase.EDITING || pendingMaze != null || pendingReplace != null
                || pendingPolish != null) {
            return false;
        }
        Optional<WorkbenchSession> next = session.withPartTransform(partId, transform);
        next.ifPresent(this::setSession);
        return next.isPresent();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if(!craftSave.isEmpty())tag.putString("Craft",craftSave);
        if(!workpiece.isEmpty())tag.put("Workpiece",workpiece.save(registries));
        if(smith!=null)tag.putUUID("Smith",smith);
        WorkbenchSession.CODEC
                .encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), session)
                .resultOrPartial(msg -> GloryForge.LOGGER.warn("Failed to encode workbench session: {}", msg))
                .ifPresent(encoded -> tag.put(TAG_SESSION, encoded));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        craftSave=tag.getString("Craft");
        workpiece=net.minecraft.world.item.ItemStack.parseOptional(registries,tag.getCompound("Workpiece"));
        smith=tag.hasUUID("Smith")?tag.getUUID("Smith"):null;
        if (tag.contains(TAG_SESSION)) {
            WorkbenchSession.CODEC
                    .parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.get(TAG_SESSION))
                    .resultOrPartial(msg -> GloryForge.LOGGER.warn("Failed to decode workbench session: {}", msg))
                    .ifPresent(decoded -> this.session = decoded);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public ModularUI createUI(Player player) {
        return WorkbenchUI.create(this, player);
    }

    @Override
    public boolean isStillValid(Player player) {
        if (level == null) {
            return false;
        }
        if (level.getBlockEntity(worldPosition) != this) {
            return false;
        }
        if (!(player.level().getBlockState(worldPosition).getBlock() instanceof WeaponWorkbenchBlock)) {
            return false;
        }
        return player.distanceToSqr(Vec3.atCenterOf(worldPosition)) <= 64.0;
    }
}
