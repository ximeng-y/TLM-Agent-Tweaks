package com.xm2nd.tlmagenttweaks.common.thinking;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThinkingSliderOptionsTest {

    @Test
    void unconfiguredAndSingleOptionCannotAdjust() {
        assertFalse(ThinkingSliderOptions.canAdjust(null));
        assertFalse(ThinkingSliderOptions.canAdjust(ModelThinkingConfig.unconfigured()));
        assertFalse(ThinkingSliderOptions.canAdjust(
                new ModelThinkingConfig(false, Set.of(ThinkingLevel.HIGH))));
    }

    @Test
    void toggleOnlyProducesNoneAndDefault() {
        ModelThinkingConfig config = new ModelThinkingConfig(true, Set.of(ThinkingLevel.DEFAULT));
        List<ThinkingSliderOptions.Option> options = ThinkingSliderOptions.build(config);
        assertTrue(ThinkingSliderOptions.canAdjust(config));
        assertEquals(List.of("none", "default"), options.stream().map(ThinkingSliderOptions.Option::id).toList());
        assertFalse(options.get(0).enabled());
        assertTrue(options.get(1).enabled());
        assertEquals(ThinkingLevel.DEFAULT, options.get(1).level());
    }

    @Test
    void levelsFollowEnumOrderWithOptionalLeadingNone() {
        ModelThinkingConfig noToggle = new ModelThinkingConfig(
                false, Set.of(ThinkingLevel.HIGH, ThinkingLevel.LOW, ThinkingLevel.MEDIUM));
        assertTrue(ThinkingSliderOptions.canAdjust(noToggle));
        assertEquals(List.of("low", "medium", "high"),
                ThinkingSliderOptions.build(noToggle).stream().map(ThinkingSliderOptions.Option::id).toList());

        ModelThinkingConfig withToggle = new ModelThinkingConfig(
                true, Set.of(ThinkingLevel.MAX, ThinkingLevel.DEFAULT, ThinkingLevel.LOW));
        assertEquals(List.of("none", "default", "low", "max"),
                ThinkingSliderOptions.build(withToggle).stream().map(ThinkingSliderOptions.Option::id).toList());
    }

    @Test
    void resolveInitialIndexRestoresValidChoiceAndFallsBackSafely() {
        ModelThinkingConfig withToggle = new ModelThinkingConfig(
                true, Set.of(ThinkingLevel.DEFAULT, ThinkingLevel.LOW, ThinkingLevel.HIGH));
        List<ThinkingSliderOptions.Option> options = ThinkingSliderOptions.build(withToggle);

        // 无记录时默认选中 default（索引 1，而非 none）
        assertEquals(1, ThinkingSliderOptions.resolveInitialIndex(withToggle, options, false, false, null));
        // 回显关闭态
        assertEquals(0, ThinkingSliderOptions.resolveInitialIndex(withToggle, options, true, false, ThinkingLevel.DEFAULT));
        // 回显已存强度
        assertEquals(3, ThinkingSliderOptions.resolveInitialIndex(withToggle, options, true, true, ThinkingLevel.HIGH));
        // 已存强度被管理员移除时回退 default
        assertEquals(1, ThinkingSliderOptions.resolveInitialIndex(withToggle, options, true, true, ThinkingLevel.MAX));

        // 不允许开关时忽略历史关闭记录，且无 default 时回退首个开启档位
        ModelThinkingConfig noDefault = new ModelThinkingConfig(
                false, Set.of(ThinkingLevel.MEDIUM, ThinkingLevel.HIGH));
        List<ThinkingSliderOptions.Option> noDefaultOptions = ThinkingSliderOptions.build(noDefault);
        assertEquals(0, ThinkingSliderOptions.resolveInitialIndex(noDefault, noDefaultOptions, true, false, ThinkingLevel.DEFAULT));
        assertEquals(1, ThinkingSliderOptions.resolveInitialIndex(noDefault, noDefaultOptions, true, true, ThinkingLevel.HIGH));
    }

    @Test
    void stopXAndNearestIndexStayFixedLengthAndEvenlySpaced() {
        // 2 档位：严格落在轨道两端
        assertEquals(10, ThinkingSliderOptions.stopX(10, 128, 2, 0));
        assertEquals(138, ThinkingSliderOptions.stopX(10, 128, 2, 1));

        // 5 档位：间距 32
        assertEquals(10, ThinkingSliderOptions.stopX(10, 128, 5, 0));
        assertEquals(42, ThinkingSliderOptions.stopX(10, 128, 5, 1));
        assertEquals(74, ThinkingSliderOptions.stopX(10, 128, 5, 2));
        assertEquals(106, ThinkingSliderOptions.stopX(10, 128, 5, 3));
        assertEquals(138, ThinkingSliderOptions.stopX(10, 128, 5, 4));

        // 鼠标坐标吸附与越界钳制
        assertEquals(0, ThinkingSliderOptions.nearestIndex(10, 128, 5, -50));
        assertEquals(0, ThinkingSliderOptions.nearestIndex(10, 128, 5, 25));
        assertEquals(1, ThinkingSliderOptions.nearestIndex(10, 128, 5, 27));
        assertEquals(2, ThinkingSliderOptions.nearestIndex(10, 128, 5, 74));
        assertEquals(4, ThinkingSliderOptions.nearestIndex(10, 128, 5, 200));
    }

    @Test
    void findStoredIndexDistinguishesPersistedChoiceFromFallback() {
        ModelThinkingConfig lowHigh = new ModelThinkingConfig(
                false, Set.of(ThinkingLevel.LOW, ThinkingLevel.HIGH));
        List<ThinkingSliderOptions.Option> options = ThinkingSliderOptions.build(lowHigh);

        // 无有效存档时返回 -1（即便初始预选索引为 0），避免点中预选档位时误跳过保存
        assertEquals(-1, ThinkingSliderOptions.findStoredIndex(lowHigh, options, false, false, null));
        assertEquals(-1, ThinkingSliderOptions.findStoredIndex(lowHigh, options, true, false, ThinkingLevel.DEFAULT));
        assertEquals(-1, ThinkingSliderOptions.findStoredIndex(lowHigh, options, true, true, ThinkingLevel.MAX));
        assertEquals(0, ThinkingSliderOptions.findStoredIndex(lowHigh, options, true, true, ThinkingLevel.LOW));
        assertEquals(1, ThinkingSliderOptions.findStoredIndex(lowHigh, options, true, true, ThinkingLevel.HIGH));
    }

    @Test
    void resolveEffectiveChoiceAppliesSoleNonDefaultLevelWhenUnstored() {
        // 未配置或仅 {default} 保持 null
        assertNull(ThinkingSliderOptions.resolveEffectiveChoice(null, null));
        assertNull(ThinkingSliderOptions.resolveEffectiveChoice(ModelThinkingConfig.unconfigured(), null));

        // 不可开关且仅允许唯一非 default 档位时，无存档或旧存档失效均直接生效该唯一档位
        ModelThinkingConfig soleHigh = new ModelThinkingConfig(false, Set.of(ThinkingLevel.HIGH));
        assertEquals(new ThinkingChoice(true, ThinkingLevel.HIGH),
                ThinkingSliderOptions.resolveEffectiveChoice(soleHigh, null));
        assertEquals(new ThinkingChoice(true, ThinkingLevel.HIGH),
                ThinkingSliderOptions.resolveEffectiveChoice(soleHigh, new ThinkingChoice(false, ThinkingLevel.DEFAULT)));
        assertEquals(new ThinkingChoice(true, ThinkingLevel.HIGH),
                ThinkingSliderOptions.resolveEffectiveChoice(soleHigh, new ThinkingChoice(true, ThinkingLevel.LOW)));

        // 允许开关或多档位时，无有效存档仍返回 null，有有效存档则返回存档
        ModelThinkingConfig toggleOnly = new ModelThinkingConfig(true, Set.of(ThinkingLevel.DEFAULT));
        assertNull(ThinkingSliderOptions.resolveEffectiveChoice(toggleOnly, null));
        assertEquals(new ThinkingChoice(false, ThinkingLevel.DEFAULT),
                ThinkingSliderOptions.resolveEffectiveChoice(toggleOnly, new ThinkingChoice(false, ThinkingLevel.DEFAULT)));

        ModelThinkingConfig multi = new ModelThinkingConfig(false, Set.of(ThinkingLevel.LOW, ThinkingLevel.HIGH));
        assertNull(ThinkingSliderOptions.resolveEffectiveChoice(multi, null));
        assertNull(ThinkingSliderOptions.resolveEffectiveChoice(multi, new ThinkingChoice(false, ThinkingLevel.DEFAULT)));
        assertEquals(new ThinkingChoice(true, ThinkingLevel.LOW),
                ThinkingSliderOptions.resolveEffectiveChoice(multi, new ThinkingChoice(true, ThinkingLevel.LOW)));
    }

    @Test
    void placePopoverAvoidsCoveringPopupWhenBothSidesTight() {
        // 常规宽屏：优先放在列表右侧
        ThinkingSliderOptions.PopoverPosition right = ThinkingSliderOptions.placePopover(
                100, 40, 200, 96, 56, 16, 156, 44, 4, 8, 640, 360, 140);
        assertEquals(304, right.x());

        // 左右放不下但列表上方空间足够时，优先落到列表上方以避开下方按钮栏
        ThinkingSliderOptions.PopoverPosition preferAbove = ThinkingSliderOptions.placePopover(
                126, 80, 220, 64, 112, 16, 156, 44, 4, 8, 427, 240, 150);
        assertEquals(32, preferAbove.y());
        assertEquals(190, preferAbove.x());
        assertTrue(preferAbove.y() + 44 <= 80);

        // 下方空间不足时落到列表上方
        ThinkingSliderOptions.PopoverPosition above = ThinkingSliderOptions.placePopover(
                126, 100, 220, 112, 132, 16, 156, 44, 4, 8, 427, 240, 150);
        assertEquals(52, above.y());
        assertTrue(above.y() + 44 <= 100);
    }

    @Test
    void placePopoverSideBottomDoesNotExceedPopupBottom() {
        // 宽屏右展，锚定最末行：底边钳制在列表底边（160 + 48 = 208），不向下压住下方按钮栏
        ThinkingSliderOptions.PopoverPosition rightLastRow = ThinkingSliderOptions.placePopover(
                303, 160, 150, 48, 192, 16, 156, 44, 4, 8, 640, 360, 210);
        assertEquals(457, rightLastRow.x());
        assertEquals(164, rightLastRow.y());
        assertEquals(208, rightLastRow.y() + 44);

        // 中窄屏左展，锚定最末行：底边同样不超过列表底边
        ThinkingSliderOptions.PopoverPosition leftLastRow = ThinkingSliderOptions.placePopover(
                223, 160, 150, 48, 192, 16, 156, 44, 4, 8, 480, 360, 210);
        assertEquals(63, leftLastRow.x());
        assertEquals(164, leftLastRow.y());
        assertEquals(208, leftLastRow.y() + 44);

        // 列表高度（32px）小于面板高度（44px）时，底边仍贴齐列表底边，顶部向上延伸而非向下侵入
        ThinkingSliderOptions.PopoverPosition shortPopup = ThinkingSliderOptions.placePopover(
                303, 176, 150, 32, 192, 16, 156, 44, 4, 8, 640, 360, 210);
        assertEquals(164, shortPopup.y());
        assertEquals(208, shortPopup.y() + 44);
    }

    @Test
    void placePopoverNarrowWindowAvoidsButtonBarAndInputBox() {
        // 427x240 下 TLM 按钮栏顶边为 150、输入框顶边为 178，6 行列表为 [126, 346) x [50, 146)
        // 末行（顶边 130）：列表下方候选 y=150 会压住 LLM 按钮与输入框，应继续尝试锚定行上方得到 (190, 82)
        ThinkingSliderOptions.PopoverPosition lastRow = ThinkingSliderOptions.placePopover(
                126, 50, 220, 96, 130, 16, 156, 44, 4, 8, 427, 240, 150);
        assertEquals(190, lastRow.x());
        assertEquals(82, lastRow.y());
        assertTrue(lastRow.y() + 44 <= 130);
        assertTrue(lastRow.y() + 44 <= 150);

        // 首行（顶边 50）：列表上方与锚定行上方均超出边距，落到锚定行下方 (190, 70)，不盖住首行入口与按钮栏
        ThinkingSliderOptions.PopoverPosition firstRow = ThinkingSliderOptions.placePopover(
                126, 50, 220, 96, 50, 16, 156, 44, 4, 8, 427, 240, 150);
        assertEquals(190, firstRow.x());
        assertEquals(70, firstRow.y());
        assertTrue(firstRow.y() >= 50 + 16);
        assertTrue(firstRow.y() + 44 <= 150);

        // 第 4 行（顶边 98）：锚定行上方 (190, 50) 底边为 94，既不压该行也不碰按钮栏
        ThinkingSliderOptions.PopoverPosition middleRow = ThinkingSliderOptions.placePopover(
                126, 50, 220, 96, 98, 16, 156, 44, 4, 8, 427, 240, 150);
        assertEquals(190, middleRow.x());
        assertEquals(50, middleRow.y());
        assertTrue(middleRow.y() + 44 <= 98);
    }

    @Test
    void placePopoverBelowPopupAndFallbackRespectBottomLimit() {
        // 下方候选确实位于 bottomLimitY 上方时仍正常选用列表下方
        ThinkingSliderOptions.PopoverPosition below = ThinkingSliderOptions.placePopover(
                100, 30, 220, 20, 34, 16, 156, 44, 4, 8, 427, 240, 100);
        assertEquals(164, below.x());
        assertEquals(54, below.y());

        // 列表下方与锚定行下方均超过 bottomLimitY 时继续跳过，最终回退也不越过 bottomLimitY
        ThinkingSliderOptions.PopoverPosition fallback = ThinkingSliderOptions.placePopover(
                126, 48, 220, 56, 48, 16, 156, 44, 4, 8, 427, 240, 108);
        assertEquals(263, fallback.x());
        assertEquals(34, fallback.y());
        assertTrue(fallback.y() + 44 <= 108);
    }
}
