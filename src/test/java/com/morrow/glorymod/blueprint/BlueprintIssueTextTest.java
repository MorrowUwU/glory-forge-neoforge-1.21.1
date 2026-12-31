package com.morrow.glorymod.blueprint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** 蓝图校验错误码/位置/英文消息的中文展示测试。 */
class BlueprintIssueTextTest {

    @Test
    void everyErrorCodeHasChineseName() {
        for (BlueprintError code : BlueprintError.values()) {
            String name = BlueprintIssueText.codeName(code);
            assertFalse(name.isBlank(), code + " should have Chinese name");
            assertFalse(name.equals(code.name()), code + " should not fall back to raw enum name");
        }
        assertEquals("必需槽位缺失", BlueprintIssueText.codeName(BlueprintError.REQUIRED_SLOT_MISSING));
        assertEquals("体积超出预算", BlueprintIssueText.codeName(BlueprintError.BUDGET_EXCEEDED));
    }

    @Test
    void requiredSlotMissingIssueIsFullyLocalized() {
        BlueprintValidator.Issue issue = new BlueprintValidator.Issue(BlueprintError.REQUIRED_SLOT_MISSING,
                BlueprintValidator.Severity.ERROR, "manifest.requiredSlots",
                "required slot 'blade' has no part");
        String line = BlueprintIssueText.format(issue);
        assertEquals("必需槽位缺失  必需槽位配置：槽位「blade」没有对应部件", line);
        assertFalse(line.contains("REQUIRED_SLOT_MISSING"));
        assertFalse(line.contains("required slot"));
        assertFalse(line.contains("manifest.requiredSlots"));
    }

    @Test
    void locationAndMessagePatternsAreLocalized() {
        assertEquals("部件 blade_a", BlueprintIssueText.location("parts/blade_a.json"));
        assertEquals("形态「glory_forge:axe」", BlueprintIssueText.location("manifest.forms[glory_forge:axe]"));
        assertEquals("已填体积 1200mb 超过体积预算 1000mb",
                BlueprintIssueText.message("filled 1200mb exceeds budget 1000mb"));
        assertEquals("部件 ID「blade」重复", BlueprintIssueText.message("duplicate part id 'blade'"));
        assertEquals("找不到动画「switch_1」", BlueprintIssueText.message("animation 'switch_1' not found in blueprint"));
        assertEquals("连接使用了未知的本地端口「base」",
                BlueprintIssueText.message("link uses unknown local port 'base'"));
        assertEquals("目标「grip」没有端口「head」",
                BlueprintIssueText.message("target 'grip' has no port 'head'"));
        assertEquals("变换包含无效数值或非正缩放",
                BlueprintIssueText.message("transform contains non-finite values or non-positive scale"));
        assertEquals("切换动画必须包含至少一个 commit_form（提交形态）标记",
                BlueprintIssueText.message("animation must contain at least one commit_form marker"));
        // 未识别消息原样返回，不吞掉信息
        assertEquals("some future message", BlueprintIssueText.message("some future message"));
    }
}
