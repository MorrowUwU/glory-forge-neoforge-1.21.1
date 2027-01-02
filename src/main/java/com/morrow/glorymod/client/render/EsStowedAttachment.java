package com.morrow.glorymod.client.render;

import com.lowdragmc.entitystudio.runtime.entity.ESMount;
import com.lowdragmc.entitystudio.runtime.entity.IESEntity;
import com.lowdragmc.entitystudio.runtime.prefab.ESObject;
import com.lowdragmc.entitystudio.runtime.prefab.PrefabInstance;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.morrow.glorymod.blueprint.BlueprintStowed;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/**
 * EntityStudio（ES）玩家模型下的腰间挂载适配（docs/71 追加）。
 *
 * <p>ES 的 {@code es:player} 替换了原版玩家模型：原版 {@code PlayerModel.body} 不再被动画驱动，而 ES 的
 * 玩家骨架（hips / spine / chest 等）会按待机、行走、侧移（walk_left/walk_right 的骨盆位移与偏航）等动作运动。
 * 若仍按原版 body 姿态挂刀鞘，侧着走时身体已偏移/转动而刀鞘留在原地，看起来挂载点错位。</p>
 *
 * <p>本类把原版身体局部空间（+X 玩家左、+Y 向下、-Z 向前，原点在颈/肩枢轴，与 {@code SheathSocket} 的挂点偏移同坐标系）
 * 绑定到 ES 骨架的指定骨骼上：取骨骼当前树空间矩阵与绑定姿态矩阵之差，再乘原版身体→ES 树空间的基准映射
 * （树空间 +Y 上、面向 -Z，与原版模型 0.9375 缩放 / 1.501 下移对应）。调用方随后仍按原版顺序平移挂点偏移并
 * {@code renderStowed}，因此编辑器/其他人视角下刀鞘始终贴在 ES 角色腰部/背部。</p>
 *
 * <p>仅在检测到 ES 模组且玩家身上存在 {@code body} 挂载实例时由 {@link StowedWeaponRenderer} 调用；
 * 未安装 ES 时该类不会被加载。</p>
 */
public final class EsStowedAttachment {

    /** 原版玩家模型缩放（PlayerRenderer.scale）。 */
    private static final float VANILLA_MODEL_SCALE = 0.9375f;
    /** 原版玩家模型下移量（LivingEntityRenderer.render 的 translate(0,-1.501,0)）。 */
    private static final float VANILLA_ARM_DROP = 1.501f;
    /** 原版 body 枢轴（颈/肩）离地高度：1.501 × 0.9375 ≈ 1.407 格。 */
    private static final float VANILLA_BODY_PIVOT_Y = VANILLA_ARM_DROP * VANILLA_MODEL_SCALE;

    /**
     * 原版身体局部空间 → ES 树空间（绑定姿态基准）：
     * p_tree = (−x_body, VANILLA_BODY_PIVOT_Y − y_body, z_body)。
     * 即先 diag(-1,-1,1)（绕 Z 转 180°），再上移枢轴高度。
     */
    private static final Matrix4f VANILLA_BODY_TO_TREE = new Matrix4f()
            .translate(0f, VANILLA_BODY_PIVOT_Y, 0f)
            .scale(-1f, -1f, 1f);

    private EsStowedAttachment() {
    }

    /**
     * 若玩家由 ES 模型驱动，把已 {@code pushPose()} 的 {@code ps} 变换到「绑定到 ES 骨骼的原版身体局部空间」并返回 true。
     * 返回 false 时调用方应走原版 body 姿态路径（未装 ES、未挂载、无对应骨骼或异常）。
     */
    public static boolean applyBodyFrame(Player player, PoseStack ps, String anchor, float partialTick) {
        if (!(player instanceof IESEntity studio)) {
            return false;
        }
        PrefabInstance instance = studio.esInstance(ESMount.BODY);
        if (instance == null) {
            return false;
        }
        ESObject root = instance.root();
        if (root == null) {
            return false;
        }
        boolean back = BlueprintStowed.BACK.equals(BlueprintStowed.normalizeAnchor(anchor));
        // 腰挂（左/右腰）跟骨盆 hips（腰带/腿根），背挂跟胸椎 chest（上背随躯干俯仰）；
        // 自定义玩家 prefab 缺少某骨骼时按顺序回退，仍找不到则交回原版路径。
        String[] candidates = back ? new String[]{"chest", "spine", "hips"} : new String[]{"hips", "spine", "chest"};
        ESObject bone = null;
        for (String name : candidates) {
            bone = root.findByPath(name);
            if (bone != null) {
                break;
            }
        }
        if (bone == null) {
            return false;
        }
        // 当前树空间矩阵（含 ES 动画姿态）
        Matrix4f boneNow = new Matrix4f(bone.transform().localToWorld());
        // 绑定姿态树空间矩阵（骨骼参考局部 TRS 沿父链累乘，不含动画）
        Matrix4f bindInv = bindTreeMatrix(bone, root);
        if (bindInv == null) {
            return false;
        }
        bindInv.invert();
        // 身体局部空间 = 骨骼当前矩阵 × 绑定矩阵⁻¹ × 原版身体→树空间基准
        Matrix4f bodyFrame = boneNow.mul(bindInv).mul(VANILLA_BODY_TO_TREE);
        // 与 ESMountRenderer.drawMounts 相同的挂载前缀：朝向 → 模型半转 → 宿主缩放 → 骨架树空间
        Quaternionf orientation = studio.esLocalOrientation(partialTick, new Quaternionf());
        ps.mulPose(orientation);
        ps.mulPose(Axis.YP.rotationDegrees(PrefabInstance.MODEL_HALF_TURN));
        float scale = instance.hostScale();
        if (scale != 1f) {
            ps.scale(scale, scale, scale);
        }
        ps.mulPose(bodyFrame);
        if (WeaponRenderProbe.ENABLED) {
            WeaponRenderProbe.esStowedAttached(bone.name());
        }
        return true;
    }

    /** 沿 ESObject 父链（根→骨骼）累乘参考局部矩阵（绑定姿态）；root 用来确认链顶属于同一棵树。 */
    private static Matrix4f bindTreeMatrix(ESObject bone, ESObject root) {
        List<ESObject> chain = new ArrayList<>();
        ESObject cursor = bone;
        while (cursor != null) {
            chain.add(cursor);
            if (cursor == root) {
                break;
            }
            cursor = cursor.parent();
        }
        if (chain.isEmpty() || chain.get(chain.size() - 1) != root) {
            // 骨骼不在该挂载树内：不用（避免两棵树空间混用）
            return null;
        }
        Matrix4f out = new Matrix4f();
        for (int i = chain.size() - 1; i >= 0; i--) {
            out.mul(new Matrix4f(chain.get(i).transform().localMatrix()));
        }
        return out;
    }
}
