package com.morrow.glorymod.form;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.craft.Care;
import org.junit.jupiter.api.Test;

/** 变形武器跨形态的耐久损伤折算：按比例继承、不会因切换形态凭空损坏、修一次全形态生效。 */
class FormDurabilityCarryTest {

    private static boolean broken(int damage, int max, int lock) {
        return max > 0 && max - damage <= lock;
    }

    @Test
    void keepsDamageRatioAndAddsSwitchCost() {
        // 同上限：只加切换消耗
        assertEquals(105, Care.switchDamage(100, 500, 500, 5, 1));
        assertEquals(5, Care.switchDamage(0, 320, 320, 5, 1));
        // 上限降低：损伤按比例折算（100/500 → 60/300）再加 5
        assertEquals(65, Care.switchDamage(100, 500, 300, 5, 1));
        // 上限提高：损伤按比例折算（40/200 → 100/500）再加 5
        assertEquals(105, Care.switchDamage(40, 200, 500, 5, 1));
        // 切换消耗可配为 0
        assertEquals(60, Care.switchDamage(100, 500, 300, 0, 1));
    }

    @Test
    void switchingToLowerDurabilityFormNeverBreaksHealthyWeapon() {
        // 500 上限下损伤 498（剩余 2 > 锁定 1，未损坏）；切到 300 上限按比例为 299，恰好等于损坏线
        assertEquals(299, Math.round(498 * 300.0 / 500.0));
        int carried = Care.switchDamage(498, 500, 300, 5, 1);
        assertEquals(298, carried);
        assertFalse(broken(carried, 300, 1), "切换形态不能把未损坏武器直接变成损坏");

        // 剩余 1 格即已损坏，不应通过切换规避：目标上限提高时损伤比例继承并保留非损坏上限
        int grown = Care.switchDamage(298, 300, 500, 5, 1);
        assertEquals(498, grown);
        assertFalse(broken(grown, 500, 1));
        // 损坏锁定值可配：lock=2 时安全线更低
        assertEquals(297, Care.switchDamage(498, 500, 300, 5, 2));
    }

    @Test
    void repairedWeaponCarriesZeroDamageToEveryForm() {
        // 修复把整把武器 damage 置 0（不区分形态），之后切换任一形态只增加一次切换消耗
        int formA = Care.switchDamage(0, 500, 500, 5, 1);
        int formB = Care.switchDamage(0, 300, 300, 5, 1);
        assertEquals(5, formA);
        assertEquals(5, formB);
        assertFalse(broken(formA, 500, 1));
        assertFalse(broken(formB, 300, 1));
        // 高损伤接近损坏但未损坏时，切换后仍可用（不会要求每个形态各修一次）
        int nearBroken = Care.switchDamage(297, 300, 500, 5, 1);
        assertTrue(nearBroken < 500 && !broken(nearBroken, 500, 1));
    }
}
