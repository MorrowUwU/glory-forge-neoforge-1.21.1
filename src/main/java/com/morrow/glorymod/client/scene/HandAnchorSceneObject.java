package com.morrow.glorymod.client.scene;

import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.ISceneRendering;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.SceneObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * 手持锚点的 3D 手臂预览：实时读取打开工作台玩家的皮肤（{@link PlayerSkin}），
 * 直接渲染原版 {@link PlayerModel} 的 {@code rightArm} 与外层 {@code rightSleeve}（正常方块人的手，
 * 自动区分 slim/wide 手臂宽度），不再用自定义多方块拼手掌。
 *
 * <p>局部约定（与手锚点部件一致）：握点位于部件原点，柄轴沿 +Y；前臂从握点后侧（-Z）伸向手腕，
 * 拇指朝 +Y（沿柄向上）。皮肤每次绘制实时从玩家 {@code getSkin()} 获取，玩家换皮肤/下载完成后立即生效。</p>
 */
public final class HandAnchorSceneObject extends SceneObject implements ISceneRendering {

    private static final int LIGHT = 0xF000F0;
    /** 握点中心在手臂局部 y 方向上的位置（像素，原版手臂 y 从 -2 到 10）。 */
    private static final float GRIP_LOCAL_Y_PX = 8.5f;

    private final Supplier<PartSceneObject> targetSupplier;
    private final Player player;
    /** 手部握点相对锚点部件的局部姿态偏移（仅平移+旋转，缩放恒为 1）。 */
    private volatile com.morrow.glorymod.part.TransformData poseOffset = com.morrow.glorymod.part.TransformData.IDENTITY;

    private PlayerModel<LivingEntity> classicModel;
    private PlayerModel<LivingEntity> slimModel;
    private boolean modelInitFailed;

    public HandAnchorSceneObject(Supplier<PartSceneObject> targetSupplier, Player player) {
        this.targetSupplier = targetSupplier;
        this.player = player;
    }

    public void setPoseOffset(com.morrow.glorymod.part.TransformData offset) {
        this.poseOffset = offset != null ? offset : com.morrow.glorymod.part.TransformData.IDENTITY;
    }

    public com.morrow.glorymod.part.TransformData getPoseOffset() {
        return poseOffset;
    }

    /** 目标部件的无缩放刚体世界矩阵（列向量正交单位化，平移保留）：手部模型绝不随部件缩放按钮改变大小。 */
    public Matrix4f cleanAnchorWorldMatrix() {
        PartSceneObject target = targetSupplier != null ? targetSupplier.get() : null;
        if (target == null || target.getScene() == null) {
            return null;
        }
        return stripScaleMatrix(target.transform().localToWorldMatrix());
    }

    /** 当前手部握点（grip 原点与朝向）在场景世界空间中的无缩放刚体矩阵 = 锚点刚体矩阵 × 手部姿态偏移。 */
    public Matrix4f handGripWorldMatrix() {
        Matrix4f anchorClean = cleanAnchorWorldMatrix();
        if (anchorClean == null) {
            return null;
        }
        return new Matrix4f(anchorClean).mul(offsetMatrix(poseOffset));
    }

    public static Matrix4f offsetMatrix(com.morrow.glorymod.part.TransformData t) {
        org.joml.Quaternionf q = new org.joml.Quaternionf(t.qx(), t.qy(), t.qz(), t.qw()).normalize();
        return new Matrix4f().translate(t.px(), t.py(), t.pz()).rotate(q);
    }

    /** 从仿射矩阵中提取纯旋转（Gram-Schmidt 去非均匀缩放与切变）+ 原平移。 */
    public static Matrix4f stripScaleMatrix(Matrix4f m) {
        Vector3f t = m.getTranslation(new Vector3f());
        Vector3f c0 = new Vector3f(m.m00(), m.m10(), m.m20());
        Vector3f c1 = new Vector3f(m.m01(), m.m11(), m.m21());
        if (c0.lengthSquared() < 1e-12f || c1.lengthSquared() < 1e-12f) {
            return new Matrix4f().translation(t);
        }
        c0.normalize();
        c1.sub(new Vector3f(c0).mul(c0.dot(c1)));
        if (c1.lengthSquared() < 1e-12f) {
            Vector3f alt = Math.abs(c0.x) < 0.9f ? new Vector3f(1f, 0f, 0f) : new Vector3f(0f, 1f, 0f);
            c1 = new Vector3f(alt).sub(new Vector3f(c0).mul(alt.dot(c0)));
        }
        c1.normalize();
        Vector3f c2 = new Vector3f(c0).cross(c1).normalize();
        Matrix4f rot = new Matrix4f().set(
                new Vector4f(c0, 0f),
                new Vector4f(c1, 0f),
                new Vector4f(c2, 0f),
                new Vector4f(0f, 0f, 0f, 1f));
        return new Matrix4f().translation(t).mul(rot);
    }

    @Override
    public void draw(PoseStack poseStack, MultiBufferSource buffer, float partialTick) {
        Matrix4f anchorClean = cleanAnchorWorldMatrix();
        if (anchorClean == null) {
            return;
        }
        AbstractClientPlayer skinOwner = resolveSkinOwner();
        if (skinOwner == null) {
            return;
        }
        PlayerSkin skin = skinOwner.getSkin();
        if (skin == null || skin.texture() == null) {
            return;
        }
        boolean slim = skin.model() == PlayerSkin.Model.SLIM;
        PlayerModel<LivingEntity> model = ensureModel(slim);
        if (model == null) {
            return;
        }
        ModelPart arm = model.rightArm;
        ModelPart sleeve = model.rightSleeve;
        resetArmPart(arm);
        resetArmPart(sleeve);

        // 模型局部坐标（1 块 = 16px）：+y 从肩指向手腕，+x 为拇指侧（见 PlayerModel/HumanoidModel 右手臂定义）。
        // 基向量（列向量）c0=模型+x→拇指方向(+Y 附近)，c1=模型+y→肘到腕方向(+Z 附近)，c2=c0×c1 保证 det=+1 不反绕序。
        Vector3f c1 = new Vector3f(0.06f, 0.12f, 1.0f).normalize();
        Vector3f up = new Vector3f(0f, 1f, 0f);
        Vector3f c0 = new Vector3f(up).sub(new Vector3f(c1).mul(up.dot(c1))).normalize();
        Vector3f c2 = new Vector3f(c0).cross(c1).normalize();
        Matrix4f basis = new Matrix4f().set(
                new Vector4f(c0, 0f),
                new Vector4f(c1, 0f),
                new Vector4f(c2, 0f),
                new Vector4f(0f, 0f, 0f, 1f));

        // 手腕握持点在手臂局部空间的位置：x 为手臂方块中心，y 靠近手掌下段，z 居中。
        float gripX = (slim ? -0.5f : -1.0f) / 16f;
        float gripY = GRIP_LOCAL_Y_PX / 16f;
        Vector3f gripMapped = basis.transformPosition(gripX, gripY, 0f, new Vector3f());

        ResourceLocation texture = skin.texture();
        int overlay = OverlayTexture.NO_OVERLAY;

        poseStack.pushPose();
        // 锚点刚体矩阵（不含任何缩放）× 玩家手部姿态偏移（仅平移+旋转）
        poseStack.mulPose(anchorClean);
        poseStack.mulPose(offsetMatrix(poseOffset));
        // 先平移再乘基矩阵，使局部握点 gLocal 精确落在握点原点：T(-B*g) * B * v = B*(v - g)
        poseStack.translate(-gripMapped.x, -gripMapped.y, -gripMapped.z);
        poseStack.mulPose(basis);

        VertexConsumer armVc = buffer.getBuffer(RenderType.entityCutoutNoCull(texture));
        arm.render(poseStack, armVc, LIGHT, overlay);
        VertexConsumer sleeveVc = buffer.getBuffer(RenderType.entityTranslucent(texture));
        sleeve.render(poseStack, sleeveVc, LIGHT, overlay);

        poseStack.popPose();
    }

    private AbstractClientPlayer resolveSkinOwner() {
        if (player instanceof AbstractClientPlayer acp) {
            return acp;
        }
        return Minecraft.getInstance().player;
    }

    private PlayerModel<LivingEntity> ensureModel(boolean slim) {
        if (modelInitFailed) {
            return null;
        }
        try {
            if (slim) {
                if (slimModel == null) {
                    slimModel = new PlayerModel<>(
                            Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM), true);
                }
                return slimModel;
            }
            if (classicModel == null) {
                classicModel = new PlayerModel<>(
                        Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
            }
            return classicModel;
        } catch (Throwable t) {
            modelInitFailed = true;
            return null;
        }
    }

    private static void resetArmPart(ModelPart part) {
        if (part == null) {
            return;
        }
        part.setPos(0f, 0f, 0f);
        part.setRotation(0f, 0f, 0f);
        part.xScale = 1f;
        part.yScale = 1f;
        part.zScale = 1f;
        part.visible = true;
        part.skipDraw = false;
    }

    @Override
    public void drawInternal(PoseStack poseStack, MultiBufferSource bufferSource, float partialTicks) {
        // 绘制矩阵基于 handAnchorPartId 对应部件而非自身 transform，全部在 draw() 中处理
    }
}
