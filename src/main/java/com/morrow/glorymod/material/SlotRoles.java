package com.morrow.glorymod.material;

import com.morrow.glorymod.part.PartLink;
import com.morrow.glorymod.part.PartState;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 槽位方向系数（纯函数，服务端权威）：
 *
 * <p>不同槽位的材料属性贡献方向不同，取代旧版“核心槽全部 ×1.2”的单一倍率：</p>
 * <ul>
 *   <li>主核心槽（各武器的主刃/主头：blade / axe_head / pickaxe_head / shovel_head / hoe_head / mace_head /
 *       trident_head / shear_blade / bow_limb / crossbow_body，每个核心槽仅第一个部件）：攻击 ×1.35、耐久 ×1.05；</li>
 *   <li>重锤核心 {@code mace_core}：攻击 ×1.10、耐久 ×1.80（固定沉重核心，偏耐久）；</li>
 *   <li>握柄 {@code grip}（核心槽，但偏攻速）：材料攻击 ×0.80、耐久 ×0.80，另给固定攻速 +0.20；</li>
 *   <li>护手 {@code guard}：攻击 ×0.75、耐久 ×1.00，固定攻速 +0.05；</li>
 *   <li>剑首 {@code pommel}：攻击 ×0.85、耐久 ×0.75，固定攻速 +0.10；</li>
 *   <li>长柄 {@code handle}（非核心，偏耐久）：攻击 ×0.90、耐久 ×1.10，固定攻速 +0.05；</li>
 *   <li>自定义 / 辅助子部件（槽位不在预设表中）：<b>按所挂接的父部件继承方向</b>——以最近的可识别槽位祖先的系数
 *       向 1.0 折减 {@code CHILD_INHERIT=0.6}（沿连接链每深一层再折减一次，最多 4 层）：</li>
 *   <ul>
 *     <li>挂在主核心下：攻击 ×1.21、耐久 ×1.03；</li>
 *     <li>挂在握柄下：攻击 ×0.88、耐久 ×0.88、固定攻速 +0.12；</li>
 *     <li>挂在护手下：攻击 ×0.85、耐久 ×1.00、固定攻速 +0.03；</li>
 *     <li>挂在剑首下：攻击 ×0.91、耐久 ×0.85、固定攻速 +0.06；</li>
 *     <li>挂在长柄下：攻击 ×0.94、耐久 ×1.06、固定攻速 +0.03；</li>
 *     <li>挂在重锤核心下：攻击 ×1.06、耐久 ×1.48；</li>
 *     <li>无连接 / 找不到可识别祖先：固定辅助槽 攻击 ×0.70、耐久 ×0.80（与旧版一致）。</li>
 *   </ul>
 *   <li>同核心槽位重复的后续部件按辅助槽 攻击 ×0.70、耐久 ×0.80。</li>
 * </ul>
 *
 * <p>说明：武器类型预设槽位（blade/guard/pommel/grip/handle 等）始终按槽位自身职责；只有非预设槽位（自定义槽
 * 的真子部件）才按父部件继承方向，因此“挂在刃上的附加件”和“挂在握柄上的附加件”收益明显不同。</p>
 *
 * <p>系数只作用于材料的 attributeBasis 属性（攻/耐/攻速），不影响模板加成、宝石、武器类型加成、重量、品质或打磨；
 * 槽位固定攻速按部件叠加一次（与品质/打磨无关）。</p>
 */
public final class SlotRoles {

    private SlotRoles() {
    }

    /** 槽位方向：攻击系数、耐久系数、攻速系数（材料攻速属性使用，目前材料均未配置攻速基值）、固定攻速加成。 */
    public record Role(double attack, double durability, double attackSpeed, double flatAttackSpeed) {
        public static final Role NEUTRAL = new Role(1.0, 1.0, 1.0, 0.0);

        public double multiplier(String attribute) {
            if (attribute == null) {
                return 1.0;
            }
            return switch (attribute) {
                case "attack" -> attack;
                case "durability" -> durability;
                case "attackSpeed" -> attackSpeed;
                default -> 1.0;
            };
        }
    }

    public static final java.util.List<String> MAIN_CORE_SLOTS = java.util.List.of(
            "blade", "axe_head", "pickaxe_head", "shovel_head", "hoe_head",
            "mace_head", "trident_head", "shear_blade", "bow_limb", "crossbow_body");

    public static final Role MAIN_CORE = new Role(1.35, 1.05, 1.0, 0.0);
    public static final Role MACE_CORE = new Role(1.10, 1.80, 1.0, 0.0);
    public static final Role GRIP = new Role(0.80, 0.80, 1.0, 0.20);
    public static final Role GUARD = new Role(0.75, 1.00, 1.0, 0.05);
    public static final Role POMMEL = new Role(0.85, 0.75, 1.0, 0.10);
    public static final Role HANDLE = new Role(0.90, 1.10, 1.0, 0.05);
    public static final Role AUX = new Role(0.70, 0.80, 1.0, 0.0);
    /** 刀鞘/剑鞘（docs/60 M4）：纯外观件，材料不提供攻击/耐久/攻速；重量另乘 sheathWeightFactor。 */
    public static final Role SHEATH = new Role(0.0, 0.0, 1.0, 0.0);
    public static final String SHEATH_SLOT = "sheath";

    public static boolean isSheath(String slot) {
        return SHEATH_SLOT.equals(slot);
    }

    public static boolean isSheath(PartState part) {
        return part != null && isSheath(part.slot());
    }

    /**
     * 按槽位名与“是否为核心槽位上的第一个部件”取方向系数。
     *
     * @param slot          部件槽位
     * @param firstInCoreSlot 该部件是否是其核心槽位上的第一个部件（非核心槽位传 true 即可）
     */
    public static Role roleFor(String slot, boolean firstInCoreSlot) {
        if (slot == null) {
            return AUX;
        }
        return switch (slot) {
            case "sheath" -> SHEATH;
            case "grip" -> firstInCoreSlot ? GRIP : AUX;
            case "mace_core" -> firstInCoreSlot ? MACE_CORE : AUX;
            case "guard" -> GUARD;
            case "pommel" -> POMMEL;
            case "handle" -> HANDLE;
            default -> MAIN_CORE_SLOTS.contains(slot) ? (firstInCoreSlot ? MAIN_CORE : AUX) : AUX;
        };
    }

    /** 非核心槽重复/自定义槽按辅助系数；核心槽位上的第一个部件按核心槽自身方向。 */
    public static Role roleFor(String slot) {
        return roleFor(slot, true);
    }

    /** 子部件相对父部件方向系数的继承强度（0.6：系数向 1.0 折减 60%）。 */
    public static final double CHILD_INHERIT = 0.6;
    /** 沿连接链继承的最大层数（超过按最后一层计）。 */
    public static final int CHILD_MAX_DEPTH = 4;

    /** 槽位是否属于武器预设槽位（有自己的方向职责）。 */
    public static boolean hasSlotRole(String slot) {
        if (slot == null) {
            return false;
        }
        return switch (slot) {
            case "grip", "guard", "pommel", "handle", "mace_core", "sheath" -> true;
            default -> MAIN_CORE_SLOTS.contains(slot);
        };
    }

    /**
     * 子部件系数：由父部件方向向中性 1.0 折减 {@link #CHILD_INHERIT}；固定攻速同比例折减。
     * 主核心子件 → 1.21/1.03；握柄子件 → 0.88/0.88 + 0.12 攻速；护手子件 → 0.85/1.00 + 0.03 攻速等。
     */
    public static Role childOf(Role parent) {
        if (parent == null) {
            return AUX;
        }
        return new Role(
                1.0 + (parent.attack() - 1.0) * CHILD_INHERIT,
                1.0 + (parent.durability() - 1.0) * CHILD_INHERIT,
                1.0 + (parent.attackSpeed() - 1.0) * CHILD_INHERIT,
                parent.flatAttackSpeed() * CHILD_INHERIT);
    }

    /**
     * 为整把武器解析每个部件的槽位方向系数：
     * <ol>
     *   <li>预设槽位：按槽位自身方向（核心槽仅第一个部件享核心方向，重复按 {@link #AUX}）；</li>
     *   <li>非预设槽位（子部件）：沿 {@link PartState#links()} 的连接图 BFS 找最近的可识别祖先，
     *       按距离深度逐层应用 {@link #childOf(Role)}；无连接或找不到祖先的回退 {@link #AUX}。</li>
     * </ol>
     *
     * @param coreSlots 该武器类型的核心槽位（{@code WeaponTypeDef.effectiveCoreSlots()}；无类型时传空集合）
     */
    public static Map<String, Role> resolve(List<PartState> parts, Set<String> coreSlots) {
        Map<String, Role> roles = new LinkedHashMap<>();
        if (parts == null || parts.isEmpty()) {
            return roles;
        }
        Set<String> cores = coreSlots == null ? Set.of() : coreSlots;
        Set<String> coreSeen = new LinkedHashSet<>();
        Map<String, Role> base = new LinkedHashMap<>();
        for (PartState p : parts) {
            if (p == null) {
                continue;
            }
            String slot = p.slot();
            if (p.partId() != null && hasSlotRole(slot)) {
                boolean core = cores.contains(slot);
                boolean first = !core || coreSeen.add(slot);
                Role r = roleFor(slot, first);
                base.put(p.partId(), r);
                roles.put(p.partId(), r);
            }
        }
        // 连接图（links 视为无向边）
        Map<String, List<String>> adj = new LinkedHashMap<>();
        for (PartState p : parts) {
            if (p != null && p.partId() != null) {
                adj.putIfAbsent(p.partId(), new ArrayList<>());
            }
        }
        for (PartState p : parts) {
            if (p == null || p.partId() == null || p.links() == null) {
                continue;
            }
            for (PartLink l : p.links()) {
                if (l == null || l.toPart() == null || l.toPart().equals(p.partId())) {
                    continue;
                }
                if (adj.containsKey(l.toPart())) {
                    adj.get(p.partId()).add(l.toPart());
                    adj.get(l.toPart()).add(p.partId());
                }
            }
        }
        // 非预设槽位：BFS 找最近的可识别祖先（只认 base 中的预设槽位），按深度折减
        for (PartState p : parts) {
            if (p == null || p.partId() == null || roles.containsKey(p.partId())) {
                continue;
            }
            Role found = null;
            int depth = 0;
            Map<String, Integer> dist = new HashMap<>();
            Deque<String> q = new ArrayDeque<>();
            dist.put(p.partId(), 0);
            q.add(p.partId());
            while (!q.isEmpty() && found == null) {
                String cur = q.poll();
                int d = dist.getOrDefault(cur, 0);
                for (String nb : adj.getOrDefault(cur, List.of())) {
                    if (dist.containsKey(nb)) {
                        continue;
                    }
                    if (base.containsKey(nb)) {
                        found = base.get(nb);
                        depth = d + 1;
                        break;
                    }
                    dist.put(nb, d + 1);
                    q.add(nb);
                }
            }
            Role r = AUX;
            if (found != null) {
                // 鞘的子部件同样不提供攻击/耐久（docs/60 M4：子部件沿链继承到 0）
                if (found == SHEATH) {
                    r = SHEATH;
                } else {
                    r = found;
                    for (int i = 0; i < Math.min(depth, CHILD_MAX_DEPTH); i++) {
                        r = childOf(r);
                    }
                }
            }
            roles.put(p.partId(), r);
        }
        return roles;
    }


    /**
     * 装配顺序（docs/54-G，纯显示用，不改变数值）：主核心槽部件 → 握柄 grip → 其余按连接图（links 无向）BFS
     * 逐件展开；孤立部件按原顺序追加。顺序与 {@link #resolve} 使用同一套核心槽概念。
     */
    public static java.util.List<String> assemblyOrder(java.util.List<PartState> parts, java.util.Set<String> coreSlots) {
        java.util.List<String> order = new java.util.ArrayList<>();
        if (parts == null || parts.isEmpty()) {
            return order;
        }
        java.util.Set<String> cores = coreSlots == null ? java.util.Set.of() : coreSlots;
        java.util.Map<String, PartState> byId = new java.util.LinkedHashMap<>();
        for (PartState p : parts) {
            if (p != null && p.partId() != null) {
                byId.putIfAbsent(p.partId(), p);
            }
        }
        java.util.Map<String, java.util.List<String>> adj = new java.util.LinkedHashMap<>();
        for (String id : byId.keySet()) {
            adj.put(id, new java.util.ArrayList<>());
        }
        for (PartState p : byId.values()) {
            if (p.links() == null) {
                continue;
            }
            for (PartLink l : p.links()) {
                if (l == null || l.toPart() == null || l.toPart().equals(p.partId())) {
                    continue;
                }
                if (!byId.containsKey(l.toPart())) {
                    continue;
                }
                if (!adj.get(p.partId()).contains(l.toPart())) {
                    adj.get(p.partId()).add(l.toPart());
                }
                if (!adj.get(l.toPart()).contains(p.partId())) {
                    adj.get(l.toPart()).add(p.partId());
                }
            }
        }
        java.util.List<String> roots = new java.util.ArrayList<>();
        for (PartState p : byId.values()) {
            String slot = p.slot();
            if (slot == null || "grip".equals(slot)) {
                continue;
            }
            Role r = roleFor(slot, true);
            if (r == MAIN_CORE || r == MACE_CORE) {
                roots.add(p.partId());
            }
        }
        // 固定根顺序：主核心 → 握柄
        for (String r : roots) {
            if (!order.contains(r)) {
                order.add(r);
            }
        }
        for (PartState p : byId.values()) {
            if ("grip".equals(p.slot()) && !order.contains(p.partId())) {
                order.add(p.partId());
            }
        }
        java.util.ArrayDeque<String> q = new java.util.ArrayDeque<>(order);
        while (!q.isEmpty()) {
            String cur = q.poll();
            for (String nb : adj.getOrDefault(cur, java.util.List.of())) {
                if (!order.contains(nb)) {
                    order.add(nb);
                    q.add(nb);
                }
            }
        }
        // 未连入的孤立部件按原顺序追加
        for (String id : byId.keySet()) {
            if (!order.contains(id)) {
                order.add(id);
            }
        }
        return java.util.List.copyOf(order);
    }
}
