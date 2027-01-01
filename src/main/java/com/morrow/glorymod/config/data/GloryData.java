package com.morrow.glorymod.config.data;

import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * 数据包内容的静态持有者（由 {@link GloryDataReloadListener} 在 /reload 或服务器启动时整表替换）。
 * 只读视图；服务端逻辑读这里，不在运行期直接读 Json。
 */
public final class GloryData {

    private static volatile Map<ResourceLocation, MaterialDef> materials = Map.of();
    private static volatile Map<ResourceLocation, WeaponTypeDef> weaponTypes = Map.of();
    private static volatile Map<ResourceLocation, PartTemplateDef> partTemplates = Map.of();
    /** 内置武器样本（glory/samples/&lt;id&gt;.json 原文，蓝图内嵌 JSON 格式）；用于战利品/创造页/命令生成预设武器。 */
    private static volatile Map<ResourceLocation, String> samples = Map.of();
    /** 剑胚定义（glory/weapon_bases/&lt;id&gt;.json，docs/60 M2）。 */
    private static volatile Map<ResourceLocation, WeaponBaseDef> weaponBases = Map.of();

    private GloryData() {
    }

    public static Map<ResourceLocation, WeaponBaseDef> weaponBases() {
        return weaponBases;
    }

    public static WeaponBaseDef weaponBase(ResourceLocation id) {
        return weaponBases.get(id);
    }

    public static void setWeaponBases(Map<ResourceLocation, WeaponBaseDef> map) {
        weaponBases = map == null ? Map.of() : map;
    }

    public static Map<ResourceLocation, String> samples() {
        return samples;
    }

    public static String sample(ResourceLocation id) {
        return samples.get(id);
    }

    public static void setSamples(Map<ResourceLocation, String> map) {
        samples = map == null ? Map.of() : map;
    }

    public static Map<ResourceLocation, MaterialDef> materials() {
        return materials;
    }

    public static Map<ResourceLocation, WeaponTypeDef> weaponTypes() {
        return weaponTypes;
    }

    public static Map<ResourceLocation, PartTemplateDef> partTemplates() {
        return partTemplates;
    }

    /** @return 找不到返回 null */
    public static MaterialDef material(ResourceLocation id) {
        return materials.get(id);
    }

    public static WeaponTypeDef weaponType(ResourceLocation id) {
        return weaponTypes.get(id);
    }

    public static PartTemplateDef partTemplate(ResourceLocation id) {
        // 不可变 Map（Map.of）用 null 作为 key 调 get 会抛 NPE（场景参考方块无模板时曾触发，docs/67 修订）
        return id == null ? null : partTemplates.get(id);
    }

    /** 重载监听与单元测试用：整表替换。 */
    public static void setMaterials(Map<ResourceLocation, MaterialDef> map) {
        materials = map;
    }

    public static void setWeaponTypes(Map<ResourceLocation, WeaponTypeDef> map) {
        weaponTypes = map;
    }

    public static void setPartTemplates(Map<ResourceLocation, PartTemplateDef> map) {
        partTemplates = map;
    }
}
