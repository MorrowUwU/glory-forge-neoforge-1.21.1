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

    private GloryData() {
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
        return partTemplates.get(id);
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
