package com.morrow.glorymod.registry;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 方块实体注册器。 */
public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, GloryForge.MODID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WeaponWorkbenchBlockEntity>> WEAPON_WORKBENCH =
            BLOCK_ENTITIES.register("weapon_workbench",
                    () -> BlockEntityType.Builder.of(WeaponWorkbenchBlockEntity::new, ModBlocks.WEAPON_WORKBENCH.get(), ModBlocks.BLUEPRINT_TABLE.get()).build(null));

    private ModBlockEntities() {
    }
}
