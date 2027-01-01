package com.morrow.glorymod.material;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.part.PartState;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/**
 * 刀鞘规则（docs/67 收紧 M4）：只有核心槽位声明包含 sheath 的武器类型（打刀）才允许设置/添加刀鞘，
 * 且刀鞘对这类武器是必需且唯一的核心槽位；其它武器类型不再自动获得刀鞘槽位。
 */
public final class SheathRules {

    private SheathRules() {
    }

    /** 该武器类型是否需要/允许刀鞘（coreSlots 含 sheath）。 */
    public static boolean typeRequiresSheath(ResourceLocation weaponTypeId) {
        if (weaponTypeId == null) {
            return false;
        }
        WeaponTypeDef def = GloryData.weaponType(weaponTypeId);
        return def != null && def.requiresSheath();
    }

    /** 槽位对该武器类型是否合法：sheath 仅对刃鞘武器开放，其余槽位不受此规则限制。 */
    public static boolean slotAllowedForType(ResourceLocation weaponTypeId, String slot) {
        if (!SlotRoles.isSheath(slot)) {
            return true;
        }
        return typeRequiresSheath(weaponTypeId);
    }

    /** 该武器类型是否允许 sheath 模板（用于模板复制/切换校验）。 */
    public static boolean templateAllowedForType(ResourceLocation weaponTypeId, String templateSlot) {
        return slotAllowedForType(weaponTypeId, templateSlot);
    }

    /**
     * 解析整把武器中属于刀鞘的部件 id 集合（鞘本体 + 沿连接链继承到鞘的子部件），
     * 与 {@link SlotRoles#resolve} 的 SHEATH 角色一致。
     */
    public static Set<String> sheathPartIds(List<PartState> parts, Set<String> coreSlots) {
        Set<String> out = new LinkedHashSet<>();
        if (parts == null || parts.isEmpty()) {
            return out;
        }
        Map<String, SlotRoles.Role> roles = SlotRoles.resolve(parts, coreSlots);
        for (PartState p : parts) {
            if (p == null || p.partId() == null) {
                continue;
            }
            if (roles.get(p.partId()) == SlotRoles.SHEATH || SlotRoles.isSheath(p)) {
                out.add(p.partId());
            }
        }
        return out;
    }

    /** 该武器类型全部核心槽位（供 SlotRoles.resolve 用）。 */
    public static Set<String> coreSlotsForType(ResourceLocation weaponTypeId) {
        if (weaponTypeId == null) {
            return Set.of();
        }
        WeaponTypeDef def = GloryData.weaponType(weaponTypeId);
        return def == null ? Set.of() : Set.copyOf(def.effectiveCoreSlots());
    }
}
