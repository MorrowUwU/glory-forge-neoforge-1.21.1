package com.morrow.glorymod.registry;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 方块注册器。 */
public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(GloryForge.MODID);

    public static final DeferredBlock<WeaponWorkbenchBlock> WEAPON_WORKBENCH = BLOCKS.register("weapon_workbench",
            () -> new WeaponWorkbenchBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).noOcclusion().lightLevel(s -> 5)
                    .strength(3.5f)
                    .sound(SoundType.METAL)));

    /** 斜面蓝图绘制台。 */
    public static final DeferredBlock<com.morrow.glorymod.workbench.BlueprintTableBlock> BLUEPRINT_TABLE =
            BLOCKS.register("blueprint_table",
                    () -> new com.morrow.glorymod.workbench.BlueprintTableBlock(BlockBehaviour.Properties.of()
                            .mapColor(MapColor.DIAMOND).noOcclusion()
                            .strength(2.5f)
                            .sound(SoundType.WOOD)));

    private ModBlocks() {
    }
}
