package com.morrow.glorymod.workbench;

import com.mojang.serialization.MapCodec;

/** 只负责建模和出图，与锻造台共用方块实体和菜单入口。 */
public class BlueprintTableBlock extends WeaponWorkbenchBlock {
    public static final MapCodec<BlueprintTableBlock> CODEC = simpleCodec(BlueprintTableBlock::new);

    public BlueprintTableBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends WeaponWorkbenchBlock> codec() {
        return CODEC;
    }
}
