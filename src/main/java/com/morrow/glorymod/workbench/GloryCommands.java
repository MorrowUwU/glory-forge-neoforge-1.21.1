package com.morrow.glorymod.workbench;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.morrow.glorymod.weapon.PresetWeapons;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** 管理员/测试命令：{@code /gloryforge sample <id> [quality]} 按内置样本生成预设武器。 */
public final class GloryCommands {

    private GloryCommands() {
    }

    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("gloryforge")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("sample")
                        .then(Commands.argument("id", ResourceLocationArgument.id())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                        PresetWeapons.ids().stream().map(ResourceLocation::toString).toList(), builder))
                                .executes(ctx -> give(ctx.getSource(),
                                        ResourceLocationArgument.getId(ctx, "id"), null))
                                .then(Commands.argument("quality", FloatArgumentType.floatArg(0f, 1f))
                                        .executes(ctx -> give(ctx.getSource(),
                                                ResourceLocationArgument.getId(ctx, "id"),
                                                FloatArgumentType.getFloat(ctx, "quality")))))));
    }

    private static int give(CommandSourceStack source, ResourceLocation id, Float quality) {
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (Exception e) {
            source.sendFailure(Component.literal("需要玩家执行该命令"));
            return 0;
        }
        // 不带 quality 时用 config/glory_presets.json 的默认品质与属性覆盖；带 quality 时只覆盖品质
        Optional<ItemStack> built = quality == null ? PresetWeapons.build(id) : PresetWeapons.build(id, quality);
        if (built.isEmpty()) {
            source.sendFailure(Component.literal("预设/样本不存在或无法生成：" + id));
            return 0;
        }
        ItemStack stack = built.get();
        String name = stack.getHoverName().getString();
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
        player.getInventory().setChanged();
        source.sendSuccess(() -> Component.literal("已给予预设武器：" + name + "（样本 " + id + "）"), false);
        return 1;
    }
}
