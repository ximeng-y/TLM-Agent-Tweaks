package com.xm2nd.tlmagenttweaks.common.thinking;

import java.util.ArrayList;
import java.util.List;

/**
 * 聊天界面内联横向思考滑块的档位模型与几何换算。
 * <p>
 * 将管理员配置的「是否允许开关思考」与「允许的思考强度集合」合并为单一有序列表：
 * 允许开关思考时，最左侧加入 {@code none} 表示关闭思考，其余允许强度按
 * {@link ThinkingLevel} 枚举顺序排布在右侧。仅当有效档位数量不少于 2 个时，
 * 聊天界面才在模型行尾展示思考调整入口。
 */
public final class ThinkingSliderOptions {

    private ThinkingSliderOptions() {
    }

    /**
     * 滑块上的单个档位。
     *
     * @param enabled {@code false} 表示 {@code none}（关闭思考），{@code true} 表示开启思考
     * @param level   对应的思考强度；关闭态固定为 {@link ThinkingLevel#DEFAULT}
     */
    public record Option(boolean enabled, ThinkingLevel level) {

        public Option {
            level = enabled && level != null ? level : ThinkingLevel.DEFAULT;
        }

        public static Option off() {
            return new Option(false, ThinkingLevel.DEFAULT);
        }

        public static Option of(ThinkingLevel level) {
            return new Option(true, level == null ? ThinkingLevel.DEFAULT : level);
        }

        /** 档位标识：关闭态返回 {@code "none"}，开启态返回对应 {@link ThinkingLevel#id()}。 */
        public String id() {
            return enabled ? level.id() : "none";
        }
    }

    /**
     * 按管理员配置生成有序的滑块档位列表。配置为 {@code null} 时返回空列表。
     */
    public static List<Option> build(ModelThinkingConfig config) {
        if (config == null) {
            return List.of();
        }
        List<Option> options = new ArrayList<>();
        if (config.toggleAllowed()) {
            options.add(Option.off());
        }
        for (ThinkingLevel level : ThinkingLevel.values()) {
            if (config.allows(level)) {
                options.add(Option.of(level));
            }
        }
        return List.copyOf(options);
    }

    /**
     * 是否允许在聊天模型列表中调整思考：有效可选档位数量至少为 2。
     */
    public static boolean canAdjust(ModelThinkingConfig config) {
        return build(config).size() >= 2;
    }

    /**
     * 查找已存选择在当前滑块档位列表中的索引；无记录或旧记录已不在允许范围内时返回 {@code -1}。
     */
    public static int findStoredIndex(ModelThinkingConfig config, List<Option> options,
                                      boolean hasStored, boolean storedEnabled, ThinkingLevel storedLevel) {
        if (!hasStored || options == null || options.isEmpty()) {
            return -1;
        }
        if (!storedEnabled) {
            if (config != null && config.toggleAllowed()) {
                for (int i = 0; i < options.size(); i++) {
                    if (!options.get(i).enabled()) {
                        return i;
                    }
                }
            }
            return -1;
        }
        if (storedLevel == null) {
            return -1;
        }
        for (int i = 0; i < options.size(); i++) {
            Option option = options.get(i);
            if (option.enabled() && option.level() == storedLevel) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 解析滑块打开时的初始选中索引：优先回显女仆已存且仍在允许范围内的选择；
     * 无记录或旧记录失效时，优先回退到开启态的 {@link ThinkingLevel#DEFAULT}，
     * 其次取首个开启态档位。
     */
    public static int resolveInitialIndex(ModelThinkingConfig config, List<Option> options,
                                          boolean hasStored, boolean storedEnabled, ThinkingLevel storedLevel) {
        if (options == null || options.isEmpty()) {
            return -1;
        }
        int storedIndex = findStoredIndex(config, options, hasStored, storedEnabled, storedLevel);
        if (storedIndex >= 0) {
            return storedIndex;
        }
        for (int i = 0; i < options.size(); i++) {
            Option option = options.get(i);
            if (option.enabled() && option.level() == ThinkingLevel.DEFAULT) {
                return i;
            }
        }
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).enabled()) {
                return i;
            }
        }
        return 0;
    }

    /**
     * 汇总服务端某次请求实际生效的思考选择：
     * <ol>
     *   <li>未配置模型思考项时返回 {@code null}，请求保持上游原样；</li>
     *   <li>女仆存在匹配当前模型且符合管理员配置约束的存档时直接生效；</li>
     *   <li>无有效存档时，若管理员配置为不可开关且仅允许唯一非 {@code default} 档位
     *       （聊天列表不展示滑块入口），则直接应用该唯一档位；其余情况返回 {@code null}。</li>
     * </ol>
     */
    public static ThinkingChoice resolveEffectiveChoice(ModelThinkingConfig config, ThinkingChoice stored) {
        if (config == null || !config.configured()) {
            return null;
        }
        if (stored != null) {
            boolean valid = (!stored.enabled() && config.toggleAllowed())
                    || (stored.enabled() && config.allows(stored.level()));
            if (valid) {
                return stored;
            }
        }
        if (!config.toggleAllowed() && config.levels().size() == 1) {
            ThinkingLevel only = config.levels().iterator().next();
            if (only != ThinkingLevel.DEFAULT) {
                return new ThinkingChoice(true, only);
            }
        }
        return null;
    }

    /**
     * 滑块面板定位结果。
     */
    public record PopoverPosition(int x, int y) {
    }

    /**
     * 计算内联滑块面板的位置：优先放在列表右侧，放不下时改到列表左侧，
     * 侧边展开时底边不超过列表底边；所有位置的底边均不超过 {@code bottomLimitY}
     * （下方按钮栏与输入框区域的顶边），避免遮挡下方控件并吞掉其点击。
     * 两侧均不足时依次尝试列表上方、列表下方、锚定行上方、锚定行下方，均不满足约束时退回锚定行附近。
     *
     * @param bottomLimitY 下方按钮栏顶边 Y 坐标
     */
    public static PopoverPosition placePopover(int popupX, int popupY, int popupWidth, int popupHeight,
                                               int anchorRowTop, int rowHeight,
                                               int panelWidth, int panelHeight,
                                               int gap, int margin,
                                               int screenWidth, int screenHeight, int bottomLimitY) {
        int maxX = Math.max(margin, screenWidth - margin - panelWidth);
        int maxBottom = Math.min(screenHeight - margin, bottomLimitY);
        int maxY = Math.max(margin, maxBottom - panelHeight);
        // 侧边展开底边不超过列表底边，避免向下探入列表下方的按钮栏
        int maxSideY = Math.max(margin, Math.min(maxY, popupY + popupHeight - panelHeight));

        int rightX = popupX + popupWidth + gap;
        if (rightX + panelWidth <= screenWidth - margin) {
            int y = clamp(anchorRowTop + rowHeight / 2 - panelHeight / 2, margin, maxSideY);
            return new PopoverPosition(rightX, y);
        }

        int leftX = popupX - gap - panelWidth;
        if (leftX >= margin) {
            int y = clamp(anchorRowTop + rowHeight / 2 - panelHeight / 2, margin, maxSideY);
            return new PopoverPosition(leftX, y);
        }

        int alignedX = clamp(popupX + popupWidth - panelWidth, margin, maxX);
        int abovePopupY = popupY - gap - panelHeight;
        if (abovePopupY >= margin && abovePopupY + panelHeight <= maxBottom) {
            return new PopoverPosition(alignedX, abovePopupY);
        }

        int belowPopupY = popupY + popupHeight + gap;
        if (belowPopupY >= margin && belowPopupY + panelHeight <= maxBottom) {
            return new PopoverPosition(alignedX, belowPopupY);
        }

        int aboveRowY = anchorRowTop - gap - panelHeight;
        if (aboveRowY >= margin && aboveRowY + panelHeight <= maxBottom) {
            return new PopoverPosition(alignedX, aboveRowY);
        }

        int belowRowY = anchorRowTop + rowHeight + gap;
        if (belowRowY >= margin && belowRowY + panelHeight <= maxBottom) {
            return new PopoverPosition(alignedX, belowRowY);
        }

        int fallbackY = clamp(anchorRowTop + rowHeight / 2 - panelHeight / 2, margin, maxSideY);
        return new PopoverPosition(maxX, fallbackY);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }

    /**
     * 计算第 {@code index} 个档位在定长轨道上的 X 坐标：
     * 首档位严格落在 {@code trackX}，末档位严格落在 {@code trackX + trackWidth}，中间等距分布。
     */
    public static int stopX(int trackX, int trackWidth, int optionCount, int index) {
        if (optionCount <= 1 || trackWidth <= 0) {
            return trackX;
        }
        int clamped = Math.max(0, Math.min(index, optionCount - 1));
        return trackX + (int) Math.round(clamped * (double) trackWidth / (optionCount - 1));
    }

    /**
     * 根据鼠标 X 坐标吸附到最近的档位索引。
     */
    public static int nearestIndex(double trackX, int trackWidth, int optionCount, double mouseX) {
        if (optionCount <= 1 || trackWidth <= 0) {
            return 0;
        }
        double ratio = (mouseX - trackX) / trackWidth;
        double clamped = Math.max(0.0, Math.min(1.0, ratio));
        return (int) Math.round(clamped * (optionCount - 1));
    }
}
