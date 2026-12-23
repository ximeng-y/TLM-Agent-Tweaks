package com.xm2nd.tlmagenttweaks.client.gui;

import com.xm2nd.tlmagenttweaks.client.ClientThinkingConfigCache;
import com.xm2nd.tlmagenttweaks.common.thinking.ModelThinkingConfig;
import com.xm2nd.tlmagenttweaks.common.thinking.ThinkingLevel;
import com.xm2nd.tlmagenttweaks.common.thinking.ThinkingSliderOptions;
import com.xm2nd.tlmagenttweaks.network.SaveThinkingChoicePayload;
import com.xm2nd.tlmagenttweaks.network.ThinkingConfigPayload;
import com.xm2nd.tlmagenttweaks.network.TweakPackets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Objects;

/**
 * 聊天界面模型列表右侧展开的内联横向思考滑块面板。
 * <p>
 * 视觉沿用 {@code AIChatScreen} 下拉列表的深色半透明底色与方形风格；滑块轨道保持固定总长，
 * 按有效档位数量等距分布刻度，两端固定落在轨道起止点。选择档位后立即向服务端发包并更新本地缓存。
 */
@OnlyIn(Dist.CLIENT)
public final class ThinkingSliderPopover {

    public static final int PANEL_WIDTH = 156;
    public static final int PANEL_HEIGHT = 44;

    private static final int GAP_FROM_POPUP = 4;
    private static final int SCREEN_MARGIN = 8;
    private static final int TRACK_PADDING_X = 14;
    private static final int TRACK_WIDTH = PANEL_WIDTH - TRACK_PADDING_X * 2;
    private static final int TRACK_CENTER_OFFSET_Y = 23;
    private static final int TRACK_HEIGHT = 4;
    private static final int THUMB_WIDTH = 8;
    private static final int THUMB_HEIGHT = 10;

    private boolean open;
    private String siteId = "";
    private String modelId = "";
    private ModelThinkingConfig config;
    private List<ThinkingSliderOptions.Option> options = List.of();
    private int selectedIndex;
    /** 与服务端/本地缓存一致的有效已存档位索引；{@code -1} 表示当前模型尚无有效已存记录。 */
    private int persistedIndex = -1;
    private boolean dragging;

    private int panelX;
    private int panelY;

    public boolean isOpen() {
        return this.open;
    }

    public String siteId() {
        return this.siteId;
    }

    public String modelId() {
        return this.modelId;
    }

    public boolean isOpenFor(String siteId, String modelId) {
        return this.open && Objects.equals(this.siteId, siteId) && Objects.equals(this.modelId, modelId);
    }

    public void open(int entityId, String siteId, String modelId, ModelThinkingConfig config) {
        List<ThinkingSliderOptions.Option> built = ThinkingSliderOptions.build(config);
        if (built.size() < 2) {
            close();
            return;
        }
        this.open = true;
        this.siteId = siteId == null ? "" : siteId;
        this.modelId = modelId == null ? "" : modelId;
        this.config = config;
        this.options = built;
        this.dragging = false;
        this.persistedIndex = resolveStoredIndex(entityId, this.siteId, this.modelId, config, built);
        this.selectedIndex = this.persistedIndex >= 0
                ? this.persistedIndex
                : ThinkingSliderOptions.resolveInitialIndex(config, built, false, false, null);
    }

    public void toggle(int entityId, String siteId, String modelId, ModelThinkingConfig config) {
        if (isOpenFor(siteId, modelId)) {
            close();
            return;
        }
        open(entityId, siteId, modelId, config);
    }

    /**
     * 服务端配置快照晚到或刷新时同步档位，配置已不再可调则自动收起。
     */
    public void syncConfig(int entityId, ModelThinkingConfig latest) {
        if (!this.open) {
            return;
        }
        if (latest == null || !ThinkingSliderOptions.canAdjust(latest)) {
            close();
            return;
        }
        if (!latest.equals(this.config)) {
            open(entityId, this.siteId, this.modelId, latest);
            return;
        }
        if (this.persistedIndex < 0 && !this.dragging) {
            int storedIndex = resolveStoredIndex(entityId, this.siteId, this.modelId, this.config, this.options);
            if (storedIndex >= 0) {
                this.persistedIndex = storedIndex;
                this.selectedIndex = storedIndex;
            }
        }
    }

    public void close() {
        this.open = false;
        this.dragging = false;
        this.persistedIndex = -1;
        this.config = null;
        this.options = List.of();
    }

    public void updateLayout(int popupX, int popupY, int popupWidth, int popupHeight,
                             int anchorRowTop, int rowHeight,
                             int screenWidth, int screenHeight, int bottomLimitY) {
        ThinkingSliderOptions.PopoverPosition pos = ThinkingSliderOptions.placePopover(
                popupX, popupY, popupWidth, popupHeight,
                anchorRowTop, rowHeight,
                PANEL_WIDTH, PANEL_HEIGHT,
                GAP_FROM_POPUP, SCREEN_MARGIN,
                screenWidth, screenHeight, bottomLimitY);
        this.panelX = pos.x();
        this.panelY = pos.y();
    }

    public boolean contains(double mouseX, double mouseY) {
        return this.open
                && mouseX >= this.panelX && mouseX < this.panelX + PANEL_WIDTH
                && mouseY >= this.panelY && mouseY < this.panelY + PANEL_HEIGHT;
    }

    public boolean handleClick(int entityId, double mouseX, double mouseY) {
        if (!contains(mouseX, mouseY)) {
            return false;
        }
        // 轨道与下方刻度标签均作为滑块点击热区，便于精确点选与按住拖拽
        if (mouseY >= this.panelY + 14 && mouseY < this.panelY + PANEL_HEIGHT - 1) {
            this.dragging = true;
            selectAtMouseX(entityId, mouseX);
        }
        return true;
    }

    /**
     * 每帧渲染前轮询左键状态支持按住拖动，避免依赖 Screen 焦点与覆写方法 Mixin。
     */
    public void updateDrag(int entityId, double mouseX) {
        if (!this.open || !this.dragging) {
            return;
        }
        long window = Minecraft.getInstance().getWindow().getWindow();
        if (GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) != GLFW.GLFW_PRESS) {
            this.dragging = false;
            return;
        }
        selectAtMouseX(entityId, mouseX);
    }

    public void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        if (!this.open || this.options.size() < 2) {
            return;
        }
        int x = this.panelX;
        int y = this.panelY;
        int right = x + PANEL_WIDTH;
        int bottom = y + PANEL_HEIGHT;

        // 面板底色与 1px 方形边框（与模型选择列表同风格）
        graphics.fill(x, y, right, bottom, 0xF0101010);
        graphics.fill(x, y, right, y + 1, 0xFF3A3A3A);
        graphics.fill(x, bottom - 1, right, bottom, 0xFF3A3A3A);
        graphics.fill(x, y, x + 1, bottom, 0xFF3A3A3A);
        graphics.fill(right - 1, y, right, bottom, 0xFF3A3A3A);

        ThinkingSliderOptions.Option current = this.options.get(this.selectedIndex);
        boolean activeThinking = current.enabled();

        // 顶部左侧标题 + 右侧当前档位全名
        String title = Component.translatable("gui.tlm_agent_tweaks.thinking.slider.title").getString();
        String valueText = Component.translatable("gui.tlm_agent_tweaks.thinking.level." + current.id()).getString();
        int titleX = x + 7;
        int headerY = y + 5;
        graphics.drawString(font, title, titleX, headerY, 0xFFADADAD, false);
        int maxValueWidth = Math.max(24, PANEL_WIDTH - 14 - font.width(title) - 6);
        String displayValue = trimToWidth(font, valueText, maxValueWidth);
        int valueX = right - 7 - font.width(displayValue);
        int valueColor = activeThinking ? 0xFF55FF55 : 0xFFC8C8C8;
        graphics.drawString(font, displayValue, valueX, headerY, valueColor, false);

        // 定长方形轨道
        int trackLeft = x + TRACK_PADDING_X;
        int trackRight = trackLeft + TRACK_WIDTH;
        int trackCenterY = y + TRACK_CENTER_OFFSET_Y;
        int trackTop = trackCenterY - TRACK_HEIGHT / 2;
        int trackBottom = trackTop + TRACK_HEIGHT;

        graphics.fill(trackLeft - 1, trackTop - 1, trackRight + 1, trackBottom + 1, 0xFF424242);
        graphics.fill(trackLeft, trackTop, trackRight, trackBottom, 0xFF262626);

        int count = this.options.size();
        int selectedStopX = ThinkingSliderOptions.stopX(trackLeft, TRACK_WIDTH, count, this.selectedIndex);
        if (activeThinking && selectedStopX > trackLeft) {
            graphics.fill(trackLeft, trackTop, selectedStopX, trackBottom, 0xFF55FF55);
        }

        // 等距方形刻度点
        for (int i = 0; i < count; i++) {
            int stopX = ThinkingSliderOptions.stopX(trackLeft, TRACK_WIDTH, count, i);
            int tickColor;
            if (i == this.selectedIndex) {
                tickColor = activeThinking ? 0xFF55FF55 : 0xFFC8C8C8;
            } else if (activeThinking && i < this.selectedIndex) {
                tickColor = 0xFF55FF55;
            } else {
                tickColor = 0xFF666666;
            }
            graphics.fill(stopX - 1, trackCenterY - 3, stopX + 1, trackCenterY + 3, tickColor);
        }

        // 方形滑块手柄
        int thumbLeft = selectedStopX - THUMB_WIDTH / 2;
        int thumbTop = trackCenterY - THUMB_HEIGHT / 2;
        int thumbRight = thumbLeft + THUMB_WIDTH;
        int thumbBottom = thumbTop + THUMB_HEIGHT;
        boolean hovered = this.dragging
                || (mouseX >= x + 4 && mouseX < right - 4 && mouseY >= y + 14 && mouseY < bottom - 1);
        int thumbFill = activeThinking
                ? (hovered ? 0xFF7BFF7B : 0xFF55FF55)
                : (hovered ? 0xFFE6E6E6 : 0xFFB8B8B8);
        graphics.fill(thumbLeft - 1, thumbTop - 1, thumbRight + 1, thumbBottom + 1, 0xFF101010);
        graphics.fill(thumbLeft, thumbTop, thumbRight, thumbBottom, thumbFill);

        // 轨道下方 0.5x 档位刻度短标签
        float scale = 0.5f;
        int labelY = y + 34;
        graphics.pose().pushPose();
        graphics.pose().scale(scale, scale, 1.0f);
        int scaledY = Math.round(labelY / scale);
        int minLabelX = Math.round((x + 4) / scale);
        int maxLabelRight = Math.round((right - 4) / scale);
        for (int i = 0; i < count; i++) {
            String stopId = this.options.get(i).id();
            int stopX = ThinkingSliderOptions.stopX(trackLeft, TRACK_WIDTH, count, i);
            int textWidth = font.width(stopId);
            int drawX = Math.round(stopX / scale) - textWidth / 2;
            if (drawX < minLabelX) {
                drawX = minLabelX;
            } else if (drawX + textWidth > maxLabelRight) {
                drawX = maxLabelRight - textWidth;
            }
            int color = i == this.selectedIndex
                    ? (activeThinking ? 0xFF55FF55 : 0xFFF3EFE0)
                    : 0xFF808080;
            graphics.drawString(font, stopId, drawX, scaledY, color, false);
        }
        graphics.pose().popPose();
    }

    private void selectAtMouseX(int entityId, double mouseX) {
        int trackLeft = this.panelX + TRACK_PADDING_X;
        int nextIndex = ThinkingSliderOptions.nearestIndex(trackLeft, TRACK_WIDTH, this.options.size(), mouseX);
        if (nextIndex < 0 || nextIndex >= this.options.size() || nextIndex == this.persistedIndex) {
            return;
        }
        this.selectedIndex = nextIndex;
        this.persistedIndex = nextIndex;
        ThinkingSliderOptions.Option option = this.options.get(nextIndex);
        TweakPackets.sendToServer(new SaveThinkingChoicePayload(
                entityId, this.siteId, this.modelId, option.enabled(), option.level().id()));
        ClientThinkingConfigCache.acceptCurrent(new ThinkingConfigPayload.CurrentChoice(
                entityId, this.siteId, this.modelId, option.enabled(), option.level().id()));
    }

    private static int resolveStoredIndex(int entityId, String siteId, String modelId,
                                          ModelThinkingConfig config,
                                          List<ThinkingSliderOptions.Option> options) {
        ThinkingConfigPayload.CurrentChoice stored = ClientThinkingConfigCache.current(entityId);
        boolean matched = stored != null && stored.siteId().equals(siteId) && stored.modelId().equals(modelId);
        ThinkingLevel storedLevel = matched ? ThinkingLevel.fromId(stored.levelId()) : null;
        return ThinkingSliderOptions.findStoredIndex(
                config, options, matched, matched && stored.enabled(), storedLevel);
    }

    private static String trimToWidth(Font font, String text, int maxWidth) {
        if (maxWidth <= 0 || font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "…";
        int trimWidth = Math.max(0, maxWidth - font.width(ellipsis));
        return font.plainSubstrByWidth(text, trimWidth) + ellipsis;
    }
}
