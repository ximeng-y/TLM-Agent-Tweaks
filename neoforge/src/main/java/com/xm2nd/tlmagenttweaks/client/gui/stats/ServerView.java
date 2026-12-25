package com.xm2nd.tlmagenttweaks.client.gui.stats;

import com.xm2nd.tlmagenttweaks.common.GranularityUtil;
import com.xm2nd.tlmagenttweaks.network.TokenStatsDataPayload;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 服务器总览视图：四色竖向堆叠柱 + 双币种成本折线 + 日期标签。
 */
public final class ServerView {

    private ServerView() {
    }

    public static void render(GuiGraphics graphics, Font font, int width, int height,
                              int mouseX, int mouseY, List<TokenStatsDataPayload.BucketDto> buckets,
                              boolean loading, Consumer<Component> tooltip) {
        int legendBottom = StatsCharts.renderLegend(graphics, font, width, 74);

        if (buckets.isEmpty()) {
            if (!loading) {
                graphics.drawCenteredString(font,
                        Component.translatable("gui.tlm_agent_tweaks.stats.empty"),
                        width / 2, height / 2, 0x999999);
            }
            return;
        }

        // 窗口级币种开关只决定折线与图例是否启用，逐桶有效性另行判断
        boolean drawCny = buckets.stream().anyMatch(TokenStatsDataPayload.BucketDto::anyCnyPrice);
        boolean drawUsd = buckets.stream().anyMatch(TokenStatsDataPayload.BucketDto::anyUsdPrice);
        if (drawCny || drawUsd) {
            legendBottom = StatsCharts.renderCostLegend(graphics, font, width, legendBottom + 4, drawCny, drawUsd);
        }

        int left = 30;
        int right = width - 30;
        int top = Math.max(92, legendBottom + 6);
        int bottom = height - 34;
        int chartWidth = right - left;
        int chartHeight = bottom - top;
        if (chartWidth <= 0 || chartHeight <= 0) {
            return;
        }

        long maxTotal = 1;
        for (TokenStatsDataPayload.BucketDto bucket : buckets) {
            maxTotal = Math.max(maxTotal, bucket.total());
        }
        // 成本折线的量纲：只纳入已启用币种中有效桶的费用
        double maxCost = 0;
        for (TokenStatsDataPayload.BucketDto bucket : buckets) {
            if (drawCny && isCostKnown(bucket, true)) {
                maxCost = Math.max(maxCost, bucket.costCny());
            }
            if (drawUsd && isCostKnown(bucket, false)) {
                maxCost = Math.max(maxCost, bucket.costUsd());
            }
        }
        if (maxCost <= 0) {
            maxCost = 1;
        }

        // 竖向堆叠柱 + 折线点
        int barCount = buckets.size();
        int pitch = Math.max(3, chartWidth / Math.max(1, barCount));
        int barWidth = Math.max(1, pitch - 1);

        boolean monthUnit = !buckets.isEmpty()
                && buckets.get(0).unitOrdinal() == GranularityUtil.BucketUnit.MONTH.ordinal();
        // Token 色块命中先收集，最后与桶费用合并为单个 tooltip 提交
        List<Component> tokenHits = new ArrayList<>();
        Consumer<Component> tokenCollector = tokenHits::add;
        for (int i = 0; i < barCount; i++) {
            TokenStatsDataPayload.BucketDto bucket = buckets.get(i);
            int barX = left + i * pitch + (pitch - barWidth) / 2;
            int centerX = barX + barWidth / 2;
            long total = bucket.total();
            if (total > 0) {
                int barBottom = bottom;
                int y1 = barBottom - StatsCharts.segHeight(bucket.input(), chartHeight, maxTotal);
                int y2 = barBottom - StatsCharts.segHeight(bucket.input() + bucket.output(), chartHeight, maxTotal);
                int y3 = barBottom - StatsCharts.segHeight(
                        bucket.input() + bucket.output() + bucket.cacheRead(), chartHeight, maxTotal);
                int y4 = barBottom - StatsCharts.segHeight(total, chartHeight, maxTotal);
                String title = StatsCharts.bucketRangeLabel(bucket);
                StatsCharts.drawSegment(graphics, barX, y1, barX + barWidth, barBottom, StatsCharts.COLOR_INPUT,
                        title, "gui.tlm_agent_tweaks.stats.legend.input", bucket.input(), mouseX, mouseY, tokenCollector);
                StatsCharts.drawSegment(graphics, barX, y2, barX + barWidth, y1, StatsCharts.COLOR_OUTPUT,
                        title, "gui.tlm_agent_tweaks.stats.legend.output", bucket.output(), mouseX, mouseY, tokenCollector);
                StatsCharts.drawSegment(graphics, barX, y3, barX + barWidth, y2, StatsCharts.COLOR_CACHE_READ,
                        title, "gui.tlm_agent_tweaks.stats.legend.cache_read", bucket.cacheRead(), mouseX, mouseY, tokenCollector);
                StatsCharts.drawSegment(graphics, barX, y4, barX + barWidth, y3, StatsCharts.COLOR_CACHE_WRITE,
                        title, "gui.tlm_agent_tweaks.stats.legend.cache_write", bucket.cacheWrite(), mouseX, mouseY, tokenCollector);
            }
            // 费用折线点：当前桶有效才画，只有紧邻前一个桶也有效才连线，未知桶直接断开
            if (drawCny && isCostKnown(bucket, true)) {
                int py = bottom - (int) Math.round(chartHeight * (bucket.costCny() / maxCost));
                graphics.fill(centerX - 1, py - 1, centerX + 2, py + 2, StatsCharts.COLOR_CNY);
                if (i > 0 && isCostKnown(buckets.get(i - 1), true)) {
                    int prevX = left + (i - 1) * pitch + (pitch - barWidth) / 2 + barWidth / 2;
                    int prevY = bottom - (int) Math.round(chartHeight * (buckets.get(i - 1).costCny() / maxCost));
                    StatsCharts.drawLine(graphics, prevX, prevY, centerX, py, StatsCharts.COLOR_CNY);
                }
            }
            if (drawUsd && isCostKnown(bucket, false)) {
                int py = bottom - (int) Math.round(chartHeight * (bucket.costUsd() / maxCost));
                graphics.fill(centerX - 1, py - 1, centerX + 2, py + 2, StatsCharts.COLOR_USD);
                if (i > 0 && isCostKnown(buckets.get(i - 1), false)) {
                    int prevX = left + (i - 1) * pitch + (pitch - barWidth) / 2 + barWidth / 2;
                    int prevY = bottom - (int) Math.round(chartHeight * (buckets.get(i - 1).costUsd() / maxCost));
                    StatsCharts.drawLine(graphics, prevX, prevY, centerX, py, StatsCharts.COLOR_USD);
                }
            }
            // 日期标签：仅画首、尾（及中间若干，视宽度）
            int labelStep = Math.max(1, 180 / Math.max(1, pitch));
            if (i == 0 || i == barCount - 1 || i % labelStep == 0) {
                LocalDate date = LocalDate.ofEpochDay(bucket.startDay());
                String label = monthUnit
                        ? date.getYear() + "-" + date.getMonthValue()
                        : date.getMonthValue() + "/" + date.getDayOfMonth();
                graphics.drawCenteredString(font, label, centerX, bottom + 3, 0x888888);
            }
        }

        int hovered = bucketIndexAt(mouseX, mouseY, left, top, bottom, pitch, barCount);
        if (hovered >= 0) {
            tooltip.accept(buildBucketTooltip(buckets.get(hovered), tokenHits));
        }
    }

    /** 桶费用是否可确定：无消耗桶费用确定为 0；有消耗桶只认当前币种自己的价格标志。 */
    private static boolean isCostKnown(TokenStatsDataPayload.BucketDto bucket, boolean cny) {
        if (bucket.total() <= 0) {
            return true;
        }
        return cny ? bucket.anyCnyPrice() : bucket.anyUsdPrice();
    }

    /** 鼠标所在桶槽位：横向为半开槽位，纵向覆盖图表并包含基线费用点。 */
    private static int bucketIndexAt(int mouseX, int mouseY, int left, int top, int bottom,
                                     int pitch, int barCount) {
        if (mouseX < left || mouseY < top || mouseY >= bottom + 2) {
            return -1;
        }
        int index = (mouseX - left) / pitch;
        if (index < 0 || index >= barCount) {
            return -1;
        }
        return index;
    }

    /** 日期 + 命中的 Token 色块内容 + 两种币种各自的费用状态，合并为单个提示。 */
    private static Component buildBucketTooltip(TokenStatsDataPayload.BucketDto bucket, List<Component> tokenHits) {
        Component tip = Component.literal(StatsCharts.bucketRangeLabel(bucket));
        for (Component hit : tokenHits) {
            // drawSegment 的文本为「日期\n类型: 数量」，首行日期已统一提供，只保留类型与精确数量
            String text = hit.getString();
            int lineBreak = text.indexOf('\n');
            String tokenLine = lineBreak >= 0 ? text.substring(lineBreak + 1) : text;
            tip = tip.copy().append("\n").append(Component.literal(tokenLine));
        }
        tip = tip.copy().append("\n").append(buildCostLine(bucket, true));
        tip = tip.copy().append("\n").append(buildCostLine(bucket, false));
        return tip;
    }

    /** 单个币种的费用状态：未知、无消耗零费用或精确费用。 */
    private static Component buildCostLine(TokenStatsDataPayload.BucketDto bucket, boolean cny) {
        MutableComponent line = Component.translatable(cny
                ? "gui.tlm_agent_tweaks.stats.cost.cny"
                : "gui.tlm_agent_tweaks.stats.cost.usd").append(": ");
        if (bucket.total() <= 0) {
            return line.append(formatCost(0))
                    .append(" (")
                    .append(Component.translatable("gui.tlm_agent_tweaks.stats.cost.no_usage"))
                    .append(")");
        }
        if (!isCostKnown(bucket, cny)) {
            return line.append(Component.translatable("gui.tlm_agent_tweaks.stats.cost.unknown"));
        }
        return line.append(formatCost(cny ? bucket.costCny() : bucket.costUsd()));
    }

    /** 精确费用文本：去掉末尾无意义零并输出普通十进制，避免小额费用被截成 0 或出现科学计数法。 */
    private static String formatCost(double value) {
        BigDecimal decimal = BigDecimal.valueOf(value).stripTrailingZeros();
        if (decimal.signum() == 0) {
            return "0";
        }
        return decimal.toPlainString();
    }
}
