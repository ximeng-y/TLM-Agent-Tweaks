package com.xm2nd.tlmagenttweaks.client.gui.stats;

import com.xm2nd.tlmagenttweaks.client.gui.NumUtil;
import com.xm2nd.tlmagenttweaks.network.TokenStatsDataPayload;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;

/**
 * 玩家排行视图：一玩家一行 + 四色横向堆叠柱 + 行滚动。
 * 布局常量集中在这里，点击命中与滚动换算复用同一套坐标。
 */
public final class RankingView {

    public static final int ROW_HEIGHT = 22;
    private static final int LEFT = 20;
    private static final int TOP = 62;
    private static final int BOTTOM_RESERVED = 30;

    private int scroll;

    /** 滚轮滚动一行（原逻辑：向上滚为正即向上翻），本次调用内即按完整行容量限制滚动位置。 */
    public void scrolled(double scrollY, int height, int rowCount) {
        int next = this.scroll - (int) Math.signum(scrollY);
        this.scroll = Math.max(0, Math.min(next, maxScroll(height, rowCount)));
    }

    /** 重置滚动位置（切页签时）。 */
    public void resetScroll() {
        this.scroll = 0;
    }

    /** 当前高度能放下的完整行数，下限为 0。 */
    private static int visibleRowCapacity(int height) {
        return Math.max(0, (height - BOTTOM_RESERVED - TOP) / ROW_HEIGHT);
    }

    /** 滚动上限：空数据或容量为 0 时归零。 */
    private static int maxScroll(int height, int rowCount) {
        int capacity = visibleRowCapacity(height);
        if (capacity <= 0 || rowCount <= 0) {
            return 0;
        }
        return Math.max(0, rowCount - capacity);
    }

    /** 钳制并返回当前有效滚动位置。 */
    private int clampScroll(int height, int rowCount) {
        this.scroll = Math.max(0, Math.min(this.scroll, maxScroll(height, rowCount)));
        return this.scroll;
    }

    /** 当前实际可见行数：不超过完整行容量，也不超过滚动位置之后的剩余行数。 */
    private static int visibleRowCount(int height, int rowCount, int scroll) {
        return Math.max(0, Math.min(visibleRowCapacity(height), rowCount - scroll));
    }

    /** 点击命中测试：返回命中的排行行号（含滚动偏移），未命中返回 -1。 */
    public int rowAt(int mouseX, int mouseY, int width, int height, int rowCount) {
        int scroll = clampScroll(height, rowCount);
        int right = width - 20;
        int visibleBottom = TOP + visibleRowCount(height, rowCount, scroll) * ROW_HEIGHT;
        if (mouseX < LEFT || mouseX >= right || mouseY < TOP || mouseY >= visibleBottom) {
            return -1;
        }
        int row = (int) ((mouseY - TOP) / ROW_HEIGHT) + scroll;
        return row >= 0 && row < rowCount ? row : -1;
    }

    public void render(GuiGraphics graphics, Font font, int width, int height, int mouseX, int mouseY,
                       List<TokenStatsDataPayload.RankEntry> ranking, boolean loading,
                       Consumer<Component> tooltip) {
        StatsCharts.renderLegend(graphics, font, width, 48);

        int scroll = clampScroll(height, ranking.size());
        if (ranking.isEmpty()) {
            if (!loading) {
                graphics.drawCenteredString(font,
                        Component.translatable("gui.tlm_agent_tweaks.stats.empty"),
                        width / 2, height / 2, 0x999999);
            }
            return;
        }

        int left = LEFT;
        int right = width - 20;
        int top = TOP;
        int visible = visibleRowCount(height, ranking.size(), scroll);
        int visibleBottom = top + visible * ROW_HEIGHT;

        long maxTotal = 1;
        for (TokenStatsDataPayload.RankEntry entry : ranking) {
            maxTotal = Math.max(maxTotal, entry.total());
        }

        graphics.enableScissor(left - 4, top - 4, right + 4, visibleBottom);
        for (int i = 0; i < visible; i++) {
            TokenStatsDataPayload.RankEntry entry = ranking.get(scroll + i);
            int y = top + i * ROW_HEIGHT;
            String name = entry.name() == null || entry.name().isBlank() ? entry.uuid() : entry.name();
            graphics.drawString(font, name, left, y, 0xFFFFFF);
            String total = NumUtil.formatTokens(entry.total());
            graphics.drawString(font, total, right - font.width(total), y, 0xCCCCCC);
            StatsCharts.drawStackedBarH(graphics, left + 90, y + 9, right - left - 90 - 50, 6,
                    entry.input(), entry.output(), entry.cacheRead(), entry.cacheWrite(), maxTotal,
                    mouseX, mouseY, name, tooltip);
        }
        graphics.disableScissor();
    }
}
