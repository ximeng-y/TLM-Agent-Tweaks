package com.xm2nd.tlmagenttweaks.common.thinking;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
}
