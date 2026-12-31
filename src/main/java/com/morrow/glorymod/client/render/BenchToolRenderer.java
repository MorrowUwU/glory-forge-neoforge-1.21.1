package com.morrow.glorymod.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.registry.ModBlockEntities;
import com.morrow.glorymod.workbench.BenchEffects;
import com.morrow.glorymod.workbench.BlueprintTableBlock;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlock;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

@EventBusSubscriber(modid = GloryForge.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BenchToolRenderer implements BlockEntityRenderer<WeaponWorkbenchBlockEntity> {
    private static final ModelResourceLocation PEN = tool("stylus");
    private static final ModelResourceLocation HAMMER = tool("smith_hammer");

    private static ModelResourceLocation tool(String name) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "block/" + name));
    }

    @SubscribeEvent
    public static void models(ModelEvent.RegisterAdditional event) {
        event.register(PEN);
        event.register(HAMMER);
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlockEntities.WEAPON_WORKBENCH.get(), context -> new BenchToolRenderer());
    }

    @Override
    public AABB getRenderBoundingBox(WeaponWorkbenchBlockEntity be) {
        return new AABB(be.getBlockPos()).expandTowards(0, 1, 0);
    }

    @Override
    public void render(WeaponWorkbenchBlockEntity be, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light, int overlay) {
        if (be.effectTick() >= BenchEffects.DURATION) return;
        var state = be.getBlockState();
        boolean drawing = state.getBlock() instanceof BlueprintTableBlock;
        float age = be.effectTick() + partialTick;
        var tip = BenchEffects.tip(drawing, age);
        var mc = Minecraft.getInstance();
        var model = mc.getModelManager().getModel(drawing ? PEN : HAMMER);
        pose.pushPose();
        pose.translate(.5, 0, .5);
        pose.mulPose(Axis.YP.rotationDegrees(BenchEffects.rotation(state.getValue(WeaponWorkbenchBlock.FACING))));
        pose.translate(tip.x, tip.y, tip.z);
        if (drawing) {
            pose.mulPose(Axis.XP.rotationDegrees(-22.5f));
            pose.mulPose(Axis.ZP.rotationDegrees(18f));
        } else {
            pose.mulPose(Axis.ZP.rotationDegrees((float) (-68 * (tip.y - 1))));
        }
        // 两个独立模型都以 (8,8,8) 为接触点。
        pose.translate(-.5, -.5, -.5);
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(RenderType.solid()),
                state, model, 1, 1, 1, light, overlay, ModelData.EMPTY, RenderType.solid());
        pose.popPose();
    }
}
