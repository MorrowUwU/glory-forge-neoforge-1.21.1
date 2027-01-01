package com.morrow.glorymod.registry;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.item.RuneInkItem;
import com.morrow.glorymod.item.WeaponBaseItem;
import com.morrow.glorymod.item.RunePenItem;
import com.morrow.glorymod.part.RuneTuning;
import com.morrow.glorymod.weapon.ModularWeaponItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 物品注册器。 */
public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(GloryForge.MODID);

    public static final DeferredItem<BlockItem> WEAPON_WORKBENCH =
            ITEMS.registerSimpleBlockItem("weapon_workbench", ModBlocks.WEAPON_WORKBENCH);

    public static final DeferredItem<BlockItem> BLUEPRINT_TABLE =
            ITEMS.registerSimpleBlockItem("blueprint_table", ModBlocks.BLUEPRINT_TABLE);

    public static final DeferredItem<Item> WEAPON_BLUEPRINT =
            ITEMS.register("weapon_blueprint", () -> new Item(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<ModularWeaponItem> MODULAR_WEAPON =
            ITEMS.register("modular_weapon", () -> new ModularWeaponItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<Item> EDGE=ITEMS.register("edge_plate",()->new Item(new Item.Properties()));
    public static final DeferredItem<Item> STEEL=ITEMS.register("steel_plate",()->new Item(new Item.Properties()));
    public static final DeferredItem<Item> DIG=ITEMS.register("dig_plate",()->new Item(new Item.Properties()));
    public static final DeferredItem<Item> WIND=ITEMS.register("wind_plate",()->new Item(new Item.Properties()));

    // 篆铭笔（5 品级）：耐久随品级提高
    public static final DeferredItem<RunePenItem> PEN_LOW =
            ITEMS.register("pen_low", () -> new RunePenItem(new Item.Properties().stacksTo(1).durability(RuneTuning.PEN_MAX_DAMAGE[0]), 0));
    public static final DeferredItem<RunePenItem> PEN_COMMON =
            ITEMS.register("pen_common", () -> new RunePenItem(new Item.Properties().stacksTo(1).durability(RuneTuning.PEN_MAX_DAMAGE[1]), 1));
    public static final DeferredItem<RunePenItem> PEN_REFINED =
            ITEMS.register("pen_refined", () -> new RunePenItem(new Item.Properties().stacksTo(1).durability(RuneTuning.PEN_MAX_DAMAGE[2]), 2));
    public static final DeferredItem<RunePenItem> PEN_SPIRIT =
            ITEMS.register("pen_spirit", () -> new RunePenItem(new Item.Properties().stacksTo(1).durability(RuneTuning.PEN_MAX_DAMAGE[3]), 3));
    public static final DeferredItem<RunePenItem> PEN_DIVINE =
            ITEMS.register("pen_divine", () -> new RunePenItem(new Item.Properties().stacksTo(1).durability(RuneTuning.PEN_MAX_DAMAGE[4]), 4));

    // 玄砂墨（5 品级）：可堆叠
    public static final DeferredItem<RuneInkItem> INK_LOW =
            ITEMS.register("ink_low", () -> new RuneInkItem(new Item.Properties().stacksTo(64), 0));
    public static final DeferredItem<RuneInkItem> INK_COMMON =
            ITEMS.register("ink_common", () -> new RuneInkItem(new Item.Properties().stacksTo(64), 1));
    public static final DeferredItem<RuneInkItem> INK_REFINED =
            ITEMS.register("ink_refined", () -> new RuneInkItem(new Item.Properties().stacksTo(64), 2));
    public static final DeferredItem<RuneInkItem> INK_SPIRIT =
            ITEMS.register("ink_spirit", () -> new RuneInkItem(new Item.Properties().stacksTo(64), 3));
    public static final DeferredItem<RuneInkItem> INK_DIVINE =
            ITEMS.register("ink_divine", () -> new RuneInkItem(new Item.Properties().stacksTo(64), 4));

    // 打磨工序工具/耗材（docs/54-A2-v3，占位贴图与模型）
    public static final DeferredItem<Item> COARSE_PAPER =
            ITEMS.register("coarse_paper", () -> new Item(new Item.Properties().stacksTo(64)));
    public static final DeferredItem<Item> PLANISHING_HAMMER =
            ITEMS.register("planishing_hammer", () -> new Item(new Item.Properties().stacksTo(64)));
    public static final DeferredItem<Item> FINE_WHETSTONE =
            ITEMS.register("fine_whetstone", () -> new Item(new Item.Properties().stacksTo(64)));
    public static final DeferredItem<Item> POLISHING_OIL =
            ITEMS.register("polishing_oil", () -> new Item(new Item.Properties().stacksTo(64)));
    public static final DeferredItem<Item> CLOTH =
            ITEMS.register("cloth", () -> new Item(new Item.Properties().stacksTo(64)));
    /** 打磨可选道具（占位贴图）：每次打磨消耗 1 个，提高随机品质落在高品质区间的概率。 */
    public static final DeferredItem<Item> POLISH_POWDER =
            ITEMS.register("polish_powder", () -> new Item(new Item.Properties().stacksTo(64)));

    /** 剑胚物品占位（docs/60 M2 修订二）：同物品 + WEAPON_BASE_ID 组件区分剑胚；数值来自 config/glory_bases.json。 */
    public static final DeferredItem<WeaponBaseItem> WEAPON_BASE =
            ITEMS.register("weapon_base", () -> new WeaponBaseItem(new Item.Properties().stacksTo(64)));

    private ModItems() {
    }
}
