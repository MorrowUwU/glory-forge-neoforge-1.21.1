package com.morrow.glorymod;

import com.mojang.logging.LogUtils;
import com.morrow.glorymod.config.GloryConfig;
import com.morrow.glorymod.config.data.GloryDataReloadListener;
import com.morrow.glorymod.registry.ModBlockEntities;
import com.morrow.glorymod.registry.ModBlocks;
import com.morrow.glorymod.registry.ModCreativeTabs;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.registry.ModItems;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.slf4j.Logger;

/**
 * Glory Forge 主类。
 *
 * <p>M0：只保留注册器骨架、服务端 TOML 配置与数据包重载监听；具体内容在各里程碑中逐步填充。</p>
 */
@Mod(GloryForge.MODID)
public class GloryForge {
    public static final String MODID = "glory_forge";
    public static final Logger LOGGER = LogUtils.getLogger();

    public GloryForge(IEventBus modEventBus, ModContainer modContainer) {
        ModBlocks.BLOCKS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITIES.register(modEventBus);
        ModDataComponents.COMPONENTS.register(modEventBus);
        ModCreativeTabs.TABS.register(modEventBus);

        // 规则数值全部在服务端 TOML（glory_forge-server.toml）
        modContainer.registerConfig(ModConfig.Type.SERVER, GloryConfig.SPEC);

        // 原版铁砧精修菜单（不依赖方块实体；两端各注册一次，客户端 holder 构建客户端 UI）
        com.lowdragmc.lowdraglib2.gui.factory.PlayerUIMenuType.register(
                com.morrow.glorymod.workbench.AnvilRefineEvents.ANVIL_REFINE_ID,
                player -> (com.lowdragmc.lowdraglib2.gui.factory.PlayerUIMenuType.PlayerUIHolder)
                        p -> com.morrow.glorymod.client.ui.WorkbenchUI.createAnvilRefine(p));

        // 数据包 JSON：材料 / 武器类型 / 部件模板
        NeoForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new GloryDataReloadListener.Materials());
        event.addListener(new GloryDataReloadListener.WeaponTypes());
        event.addListener(new GloryDataReloadListener.PartTemplates());
        event.addListener(new GloryDataReloadListener.WeaponBases());
        event.addListener(new GloryDataReloadListener.Samples());
        // /gloryforge sample <id> [quality]：按内置样本生成预设武器（测试/管理员用）
        NeoForge.EVENT_BUS.addListener(com.morrow.glorymod.workbench.GloryCommands::onRegisterCommands);
    }
}
