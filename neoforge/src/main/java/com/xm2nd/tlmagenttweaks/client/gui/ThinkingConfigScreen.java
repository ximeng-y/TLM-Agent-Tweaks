package com.xm2nd.tlmagenttweaks.client.gui;

import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.button.FlatColorButton;
import com.xm2nd.tlmagenttweaks.common.thinking.ModelThinkingConfig;
import com.xm2nd.tlmagenttweaks.common.thinking.ThinkingLevel;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 单模型思考配置弹窗（站点编辑器的管理员入口）。
 * <p>
 * 左侧勾选「可开关思考模式」，右侧勾选支持的思考强度（默认仅 default）；
 * 确认后经回调写回站点编辑器 Mixin 的暂存表，随 buildSite 一起持久化。
 */
@OnlyIn(Dist.CLIENT)
public class ThinkingConfigScreen extends Screen {

    private static final int PANEL_WIDTH = 264;
    private static final int PANEL_HEIGHT = 210;
    private static final int TITLE_HEIGHT = 20;
    private static final int CLOSE_BUTTON_SIZE = 16;
    /** 1.21.1 的 Checkbox 自带队高（builder 构造），行距按 20 排布 */
    private static final int LEVEL_ROW_HEIGHT = 20;

    private final Screen parent;
    private final String model;
    private final Consumer<ModelThinkingConfig> onApply;

    private Checkbox toggleCheckbox;
    private Checkbox[] levelBoxes = new Checkbox[ThinkingLevel.values().length];
    private ThinkingLevel[] boxLevels = ThinkingLevel.values();

    private int panelLeft;
    private int panelRight;
    private int panelTop;
    private int panelBottom;
    private boolean currentToggle;
    private Set<ThinkingLevel> currentLevels;
    private long appliedTimestamp = -1;

    public ThinkingConfigScreen(Screen parent, String model, ModelThinkingConfig current,
                                Consumer<ModelThinkingConfig> onApply) {
        super(Component.translatable("gui.tlm_agent_tweaks.thinking.title"));
        this.parent = parent;
        this.model = model == null ? "" : model;
        ModelThinkingConfig config = current == null ? ModelThinkingConfig.unconfigured() : current;
        this.onApply = onApply;
        this.currentToggle = config.toggleAllowed();
        this.currentLevels = new LinkedHashSet<>(config.levels());
    }

    @Override
    protected void init() {
        // 窗口缩放重建控件前同步当前勾选态，避免已修改的选项被还原
        if (this.toggleCheckbox != null) {
            this.currentToggle = this.toggleCheckbox.selected();
            Set<ThinkingLevel> selected = new LinkedHashSet<>();
            for (int i = 0; i < this.levelBoxes.length; i++) {
                Checkbox box = this.levelBoxes[i];
                if (box != null && box.selected()) {
                    selected.add(this.boxLevels[i]);
                }
            }
            this.currentLevels = selected;
        }
        this.clearWidgets();

        int panelWidth = Math.min(PANEL_WIDTH, Math.max(220, this.width - 24));
        int panelHeight = Math.min(PANEL_HEIGHT, Math.max(160, this.height - 24));
        this.panelLeft = (this.width - panelWidth) / 2;
        this.panelRight = this.panelLeft + panelWidth;
        this.panelTop = Math.max(6, (this.height - panelHeight) / 2);
        this.panelBottom = this.panelTop + panelHeight;

        int contentLeft = this.panelLeft + 12;
        int columnLeft = this.panelLeft + panelWidth / 2 + 4;

        // 标题栏右上角取消（关闭）按钮
        this.addRenderableWidget(new FlatColorButton(
                this.panelRight - CLOSE_BUTTON_SIZE - 2, this.panelTop + 2,
                CLOSE_BUTTON_SIZE, CLOSE_BUTTON_SIZE,
                Component.literal("×"), b -> this.onClose()));

        this.toggleCheckbox = this.addRenderableWidget(Checkbox.builder(
                        Component.translatable("gui.tlm_agent_tweaks.thinking.toggle_allowed"), this.font)
                .pos(contentLeft, this.panelTop + TITLE_HEIGHT + 16)
                .selected(this.currentToggle)
                .build());

        ThinkingLevel[] levels = ThinkingLevel.values();
        for (int i = 0; i < levels.length; i++) {
            ThinkingLevel level = levels[i];
            this.levelBoxes[i] = this.addRenderableWidget(Checkbox.builder(
                            Component.translatable("gui.tlm_agent_tweaks.thinking.level." + level.id()), this.font)
                    .pos(columnLeft, this.panelTop + TITLE_HEIGHT + 4 + i * LEVEL_ROW_HEIGHT)
                    .selected(this.currentLevels.contains(level))
                    .build());
        }

        Component applyLabel = Component.translatable("gui.tlm_agent_tweaks.thinking.apply");
        Component applyAndExitLabel = Component.translatable("gui.tlm_agent_tweaks.thinking.apply_and_exit");
        int applyWidth = Math.max(44, this.font.width(applyLabel) + 12);
        int applyAndExitWidth = Math.max(64, this.font.width(applyAndExitLabel) + 12);
        int applyAndExitX = this.panelRight - 4 - applyAndExitWidth;
        int applyX = applyAndExitX - 4 - applyWidth;

        // 右下角：左侧「应用」，右侧「应用并退出」
        this.addRenderableWidget(new FlatColorButton(
                applyX, this.panelBottom - 26, applyWidth, 16,
                applyLabel, b -> this.applyConfig(false)));
        this.addRenderableWidget(new FlatColorButton(
                applyAndExitX, this.panelBottom - 26, applyAndExitWidth, 16,
                applyAndExitLabel, b -> this.applyConfig(true)));
    }

    private void applyConfig(boolean closeAfter) {
        boolean toggleAllowed = this.toggleCheckbox != null && this.toggleCheckbox.selected();
        Set<ThinkingLevel> levels = new LinkedHashSet<>();
        for (int i = 0; i < this.levelBoxes.length; i++) {
            Checkbox box = this.levelBoxes[i];
            if (box != null && box.selected()) {
                levels.add(this.boxLevels[i]);
            }
        }
        boolean fallbackApplied = levels.isEmpty();
        if (fallbackApplied) {
            levels.add(ThinkingLevel.DEFAULT);
        }
        this.currentToggle = toggleAllowed;
        this.currentLevels = new LinkedHashSet<>(levels);
        if (this.onApply != null) {
            this.onApply.accept(new ModelThinkingConfig(toggleAllowed, levels));
        }
        if (closeAfter) {
            this.onClose();
            return;
        }
        this.appliedTimestamp = System.currentTimeMillis();
        // 全不选兜底为 default 时刷新勾选框，保持界面与实际应用配置一致
        if (fallbackApplied) {
            this.toggleCheckbox = null;
            this.init();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics, mouseX, mouseY, partialTick);
        // 轻微模糊 + 灰暗遮罩，突出弹窗可读性
        graphics.fillGradient(0, 0, this.width, this.height, 0x60101010, 0x60101010);

        graphics.fillGradient(this.panelLeft, this.panelTop, this.panelRight, this.panelBottom,
                0xE0202020, 0xE0202020);
        // 标题条与正文色差区分
        graphics.fillGradient(this.panelLeft, this.panelTop, this.panelRight, this.panelTop + TITLE_HEIGHT,
                0xFF3A3A55, 0xFF3A3A55);

        int columnLeft = this.panelLeft + this.panelWidth() / 2 + 4;
        int modelMaxWidth = Math.max(20, columnLeft - (this.panelLeft + 8) - 4);
        graphics.drawString(this.font, truncate(this.model, modelMaxWidth), this.panelLeft + 8,
                this.panelTop + 6, 0xFFF3EFE0);

        // 右侧列标题避让右上角关闭按钮
        int levelsLabelMaxWidth = Math.max(20, this.panelRight - CLOSE_BUTTON_SIZE - 6 - columnLeft);
        String levelsLabel = Component.translatable("gui.tlm_agent_tweaks.thinking.levels_label").getString();
        graphics.drawString(this.font, truncate(levelsLabel, levelsLabelMaxWidth),
                columnLeft, this.panelTop + 6, 0xFFAAAAAA);

        if (this.appliedTimestamp > 0 && System.currentTimeMillis() - this.appliedTimestamp < 2000) {
            graphics.drawString(this.font,
                    Component.translatable("gui.tlm_agent_tweaks.thinking.applied"),
                    this.panelLeft + 12, this.panelBottom - 22, 0xFF77DD77);
        }

        for (Renderable renderable : this.renderables) {
            renderable.render(graphics, mouseX, mouseY, partialTick);
        }
    }

    private String truncate(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String suffix = "…";
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            String candidate = result + String.valueOf(text.charAt(i)) + suffix;
            if (this.font.width(candidate) > maxWidth) {
                break;
            }
            result.append(text.charAt(i));
        }
        return result + suffix;
    }

    private int panelWidth() {
        return this.panelRight - this.panelLeft;
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
