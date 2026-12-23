package com.xm2nd.tlmagenttweaks.mixin;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.MaidAIChatManager;
import com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid.ai.AIChatScreen;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.button.FlatColorButton;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.network.NetworkHandler;
import com.github.tartaricacid.touhoulittlemaid.network.message.ai.SaveMaidAIDataMessage;
import com.xm2nd.tlmagenttweaks.client.ClientThinkingConfigCache;
import com.xm2nd.tlmagenttweaks.client.gui.AIChatPopupAccess;
import com.xm2nd.tlmagenttweaks.client.gui.SelfTalkNavigationBridge;
import com.xm2nd.tlmagenttweaks.client.gui.SettingsNavigationController;
import com.xm2nd.tlmagenttweaks.client.gui.ThinkingSliderPopover;
import com.xm2nd.tlmagenttweaks.common.thinking.ModelThinkingConfig;
import com.xm2nd.tlmagenttweaks.common.thinking.ThinkingSliderOptions;
import com.xm2nd.tlmagenttweaks.network.RequestThinkingConfigPayload;
import com.xm2nd.tlmagenttweaks.network.TweakPackets;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Objects;

/**
 * 在 AI 聊天输入界面左侧按钮组末尾追加 Agent Tweaks 入口，并在 LLM 模型下拉列表中内联提供
 * 行尾 {@code 🧠} 按钮与横向方形思考滑块面板（issue #54）。
 * <p>
 * Self-Talk 已安装时保留其第 4 槽，本 mod 使用第 5 槽提供直接进入 Tweaks 的入口；
 * 接入设置导航桥后，两个入口仍共用页面切换导航。
 * <p>
 * 注入点均选 TLM 自有私有方法（{@code addLeftButtons} / {@code refreshSelectorButtons} /
 * {@code renderPopup} / {@code tryClickPopup}）：Forge 1.20.1 生产环境会把覆写原版的方法重命名为
 * SRG 名，TLM 自有方法名则保持可读，因此注入点在有/无重映射表时都成立。
 * <p>
 * 本类继承 {@link Screen}（目标类的父类）：mixin 合并时父类不参与合并，仅用于让
 * {@code this.addRenderableWidget(...)} 及 {@code this.font}/{@code width}/{@code height}
 * 满足编译期访问与 reobf 重映射。mixin 类不会被实例化，构造器仅满足语法。
 */
@Mixin(AIChatScreen.class)
public abstract class AIChatScreenMixin extends Screen {

    @Unique
    private static final int tlmAgentTweaks$POPUP_ROW_HEIGHT = 16;

    @Unique
    private static final int tlmAgentTweaks$THINKING_BTN_SIZE = 14;

    @Shadow(remap = false)
    @Final
    private EntityMaid maid;

    @Shadow(remap = false)
    @Final
    private MaidAIChatManager manager;

    @Shadow(remap = false)
    private int popupScrollOffset;

    @Shadow(remap = false)
    private FlatColorButton llmButton;

    @Shadow(remap = false)
    private void ensureValidSelections() {
    }

    @Shadow(remap = false)
    private void refreshSelectorButtons() {
    }

    @Shadow(remap = false)
    private String trimToWidth(String text, int maxWidth) {
        return text;
    }

    @Unique
    private final ThinkingSliderPopover tlmAgentTweaks$slider = new ThinkingSliderPopover();

    @Unique
    private boolean tlmAgentTweaks$keepSliderOnRefresh;

    protected AIChatScreenMixin() {
        super(Component.empty());
    }

    /**
     * {@code addLeftButtons} 方法体会把 {@code leftX} 参数逐步推进（每个按钮后
     * {@code leftX += size + gap}），因此 TAIL 处的 {@code leftX} 已是第 3 个按钮的位置，
     * 第 4 个按钮只需再前进一组间距。
     */
    @Inject(method = "addLeftButtons", at = @At("TAIL"), remap = false)
    private void tlmAgentTweaks$addTweaksEntryButton(int leftX, int y, int size, int gap, CallbackInfo ci) {
        boolean selfTalkLoaded = ModList.get().isLoaded("maid_self_talk");
        // 单装时占第 4 槽；Self-Talk 已占用第 4 槽，本 mod 用第 5 槽
        int slot = selfTalkLoaded ? 2 : 1;
        int x = leftX + slot * (size + gap);
        String tooltipKey = selfTalkLoaded && !SelfTalkNavigationBridge.isAvailable()
                ? "gui.tlm_agent_tweaks.button.legacy_settings_entry.tip"
                : "gui.tlm_agent_tweaks.button.settings_entry.tip";

        FlatColorButton button = new FlatColorButton(x, y, size, size,
                Component.literal("🧩"), b ->
                SettingsNavigationController.openTweaks(this.maid, (AIChatScreen) (Object) this))
                .setTooltips(tooltipKey);
        this.addRenderableWidget(button);

        // 每次构建聊天界面（init 会重建 addLeftButtons）刷新一次思考配置快照
        // （附带当前女仆，服务端回带其已存思考选择）
        TweakPackets.sendToServer(new RequestThinkingConfigPayload(this.maid.getId()));
    }

    @Inject(method = "refreshSelectorButtons", at = @At("TAIL"), remap = false)
    private void tlmAgentTweaks$syncSliderLifecycle(CallbackInfo ci) {
        if (this.tlmAgentTweaks$keepSliderOnRefresh) {
            return;
        }
        AIChatScreen screen = (AIChatScreen) (Object) this;
        if (!AIChatPopupAccess.isLlmPopupOpen(screen)) {
            this.tlmAgentTweaks$slider.close();
        }
    }

    @Inject(method = "renderPopup", at = @At("HEAD"), cancellable = true, remap = false)
    private void tlmAgentTweaks$renderLlmPopupWithThinking(GuiGraphics graphics, int mouseX, int mouseY,
                                                           CallbackInfo ci) {
        AIChatScreen screen = (AIChatScreen) (Object) this;
        if (!AIChatPopupAccess.isLlmPopupOpen(screen)) {
            return;
        }
        AIChatPopupAccess.Snapshot snapshot = AIChatPopupAccess.readGeometry(screen);
        if (snapshot == null) {
            this.tlmAgentTweaks$slider.close();
            return;
        }
        List<AIChatPopupAccess.Item> entries = snapshot.entries();
        if (entries.isEmpty()) {
            this.tlmAgentTweaks$slider.close();
            ci.cancel();
            return;
        }

        int x = snapshot.x();
        int y = snapshot.y();
        int width = snapshot.width();
        int visible = snapshot.visibleCount();
        int height = snapshot.height(tlmAgentTweaks$POPUP_ROW_HEIGHT);
        boolean hasScrollbar = snapshot.hasScrollbar();
        int endIndex = Math.min(entries.size(), this.popupScrollOffset + visible);

        // 先刷新底层控件批次，再抬升 Z 轴绘制下拉列表与思考滑块，防止按钮底图或图标穿透浮层
        graphics.flush();
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(0.0F, 0.0F, 350.0F);

            // 列表背景（与 TLM 原生下拉框保持一致）
            graphics.fill(x, y, x + width, y + height, 0xF0101010);

            int btnX = tlmAgentTweaks$thinkingButtonX(x, width, hasScrollbar);
            int contentRight = hasScrollbar ? x + width - 6 : x + width - 1;

            for (int i = this.popupScrollOffset; i < endIndex; i++) {
                AIChatPopupAccess.Item entry = entries.get(i);
                int renderIndex = i - this.popupScrollOffset;
                int top = y + renderIndex * tlmAgentTweaks$POPUP_ROW_HEIGHT;

                if (entry.header()) {
                    graphics.drawString(this.font, this.trimToWidth(entry.label().getString(), width - 12),
                            x + 6, top + 4, 0xFFF2F2F2, false);
                    continue;
                }

                ModelThinkingConfig config = ClientThinkingConfigCache.get(entry.site(), entry.model());
                boolean adjustable = ThinkingSliderOptions.canAdjust(config);

                boolean hoverRow = x <= mouseX && mouseX < contentRight
                        && top <= mouseY && mouseY < top + tlmAgentTweaks$POPUP_ROW_HEIGHT;
                boolean hoverButton = adjustable && hoverRow
                        && btnX <= mouseX && mouseX < btnX + tlmAgentTweaks$THINKING_BTN_SIZE;
                boolean hoverMain = hoverRow && !hoverButton;

                int mainRight = adjustable ? btnX - 1 : x + width - 1;
                if (entry.selected()) {
                    graphics.fill(x + 1, top + 1, mainRight, top + tlmAgentTweaks$POPUP_ROW_HEIGHT - 1, 0x1F55FF55);
                    graphics.fill(x + 1, top + 1, x + 3, top + tlmAgentTweaks$POPUP_ROW_HEIGHT - 1, 0xFF55FF55);
                } else if (hoverMain) {
                    graphics.fill(x + 1, top + 1, mainRight, top + tlmAgentTweaks$POPUP_ROW_HEIGHT - 1, 0xFF3C3C3C);
                }

                int textColor = entry.selected() ? 0xFF55FF55 : hoverMain ? 0xFFF3EFE0 : 0xFF989898;
                // 有行尾按钮时扣减模型名最大宽度，避免长名称与按钮重叠
                int textMaxWidth = adjustable ? Math.max(0, btnX - x - 17) : width - 28;
                graphics.drawString(this.font, this.trimToWidth(entry.label().getString(), textMaxWidth),
                        x + 12, top + 4, textColor, false);

                if (adjustable) {
                    boolean expanded = this.tlmAgentTweaks$slider.isOpenFor(entry.site(), entry.model());
                    int btnTop = top + 1;
                    int btnBottom = btnTop + tlmAgentTweaks$THINKING_BTN_SIZE;
                    int btnRight = btnX + tlmAgentTweaks$THINKING_BTN_SIZE;

                    // 左侧微弱竖分割线，与列表风格统一并区分两个点击区
                    graphics.fill(btnX - 1, btnTop + 1, btnX, btnBottom - 1, 0x38FFFFFF);

                    if (expanded) {
                        graphics.fill(btnX, btnTop, btnRight, btnBottom, 0x3555FF55);
                    } else if (hoverButton) {
                        graphics.fill(btnX, btnTop, btnRight, btnBottom, 0xFF4A4A4A);
                    } else if (entry.selected()) {
                        graphics.fill(btnX, btnTop, btnRight, btnBottom, 0x1F55FF55);
                    } else if (hoverMain) {
                        graphics.fill(btnX, btnTop, btnRight, btnBottom, 0xFF282828);
                    }

                    String icon = "🧠";
                    int iconX = btnX + (tlmAgentTweaks$THINKING_BTN_SIZE - this.font.width(icon)) / 2;
                    int iconColor = (expanded || entry.selected()) ? 0xFF55FF55
                            : hoverButton ? 0xFFF3EFE0 : 0xFF989898;
                    graphics.drawString(this.font, icon, iconX, top + 4, iconColor, false);
                }
            }

            // 滚动条（与 TLM 原生保持一致）
            if (hasScrollbar) {
                int barX = x + width - 4;
                int thumbHeight = Math.max(10, visible * visible * tlmAgentTweaks$POPUP_ROW_HEIGHT / entries.size());
                int scrollRange = Math.max(1, entries.size() - visible);
                int thumbOffset = (height - thumbHeight) * this.popupScrollOffset / scrollRange;
                graphics.fill(barX - 1, y + thumbOffset + 1, barX + 2, y + thumbOffset + thumbHeight - 1, 0xFF55FF55);
            }

            // 横向思考滑块面板
            if (this.tlmAgentTweaks$slider.isOpen()) {
                int anchorIndex = tlmAgentTweaks$findEntryIndex(entries,
                        this.tlmAgentTweaks$slider.siteId(), this.tlmAgentTweaks$slider.modelId());
                if (anchorIndex < 0) {
                    this.tlmAgentTweaks$slider.close();
                } else {
                    ModelThinkingConfig latest = ClientThinkingConfigCache.get(
                            this.tlmAgentTweaks$slider.siteId(), this.tlmAgentTweaks$slider.modelId());
                    this.tlmAgentTweaks$slider.syncConfig(this.maid.getId(), latest);
                    if (this.tlmAgentTweaks$slider.isOpen()) {
                        int rel = anchorIndex - this.popupScrollOffset;
                        if (rel < 0 || rel >= visible) {
                            // 锚定模型行滚出列表可视区域时收起滑块，避免面板错位贴在其他模型行旁
                            this.tlmAgentTweaks$slider.close();
                        } else {
                            int anchorRowTop = y + rel * tlmAgentTweaks$POPUP_ROW_HEIGHT;
                            // 底边上限取按钮栏顶边，避免窄屏兜底位置遮挡按钮栏与输入框并拦截其点击
                            int bottomLimitY = this.llmButton != null ? this.llmButton.getY() : this.height / 2 + 30;
                            this.tlmAgentTweaks$slider.updateLayout(x, y, width, height, anchorRowTop,
                                    tlmAgentTweaks$POPUP_ROW_HEIGHT, this.width, this.height, bottomLimitY);
                            this.tlmAgentTweaks$slider.updateDrag(this.maid.getId(), mouseX);
                            this.tlmAgentTweaks$slider.render(graphics, this.font, mouseX, mouseY);
                        }
                    }
                }
            }

            graphics.flush();
        } finally {
            graphics.pose().popPose();
        }

        ci.cancel();
    }

    @Inject(method = "tryClickPopup", at = @At("HEAD"), cancellable = true, remap = false)
    private void tlmAgentTweaks$handleLlmPopupClick(double mouseX, double mouseY,
                                                    CallbackInfoReturnable<Boolean> cir) {
        AIChatScreen screen = (AIChatScreen) (Object) this;
        if (!AIChatPopupAccess.isLlmPopupOpen(screen)) {
            return;
        }
        // 优先处理右侧思考滑块面板点击，避免误关闭下拉列表
        if (this.tlmAgentTweaks$slider.handleClick(this.maid.getId(), mouseX, mouseY)) {
            cir.setReturnValue(true);
            return;
        }

        AIChatPopupAccess.Snapshot snapshot = AIChatPopupAccess.readGeometry(screen);
        if (snapshot == null || !snapshot.contains(mouseX, mouseY, tlmAgentTweaks$POPUP_ROW_HEIGHT)
                || snapshot.entries().isEmpty()) {
            return;
        }

        List<AIChatPopupAccess.Item> entries = snapshot.entries();
        if (snapshot.hasScrollbar() && mouseX >= snapshot.x() + snapshot.width() - 6) {
            return;
        }

        int index = this.popupScrollOffset + (int) ((mouseY - snapshot.y()) / tlmAgentTweaks$POPUP_ROW_HEIGHT);
        if (index < 0 || index >= entries.size()) {
            return;
        }

        AIChatPopupAccess.Item entry = entries.get(index);
        if (entry.header()) {
            return;
        }

        ModelThinkingConfig config = ClientThinkingConfigCache.get(entry.site(), entry.model());
        if (ThinkingSliderOptions.canAdjust(config)) {
            int btnX = tlmAgentTweaks$thinkingButtonX(snapshot.x(), snapshot.width(), snapshot.hasScrollbar());
            if (mouseX >= btnX && mouseX < btnX + tlmAgentTweaks$THINKING_BTN_SIZE) {
                if (!entry.selected()) {
                    // 未选中模型点击行尾 🧠 时自动切换并保存模型，同时保持列表展开
                    this.manager.llmSite = entry.site();
                    this.manager.llmModel = entry.model();
                    this.ensureValidSelections();
                    NetworkHandler.CHANNEL.sendToServer(new SaveMaidAIDataMessage(this.maid.getId(), this.manager));

                    int savedOffset = this.popupScrollOffset;
                    this.tlmAgentTweaks$keepSliderOnRefresh = true;
                    try {
                        this.refreshSelectorButtons();
                    } finally {
                        this.tlmAgentTweaks$keepSliderOnRefresh = false;
                    }
                    int maxOffset = Math.max(0, entries.size() - snapshot.visibleCount());
                    this.popupScrollOffset = Math.max(0, Math.min(savedOffset, maxOffset));
                    this.tlmAgentTweaks$slider.open(this.maid.getId(), entry.site(), entry.model(), config);
                } else {
                    this.tlmAgentTweaks$slider.toggle(this.maid.getId(), entry.site(), entry.model(), config);
                }
                cir.setReturnValue(true);
                return;
            }
        }

        // 点击模型行主体：收起滑块面板，交由 TLM 原逻辑直接切换模型并关闭下拉列表
        this.tlmAgentTweaks$slider.close();
    }

    @Unique
    private static int tlmAgentTweaks$thinkingButtonX(int popupX, int popupWidth, boolean hasScrollbar) {
        int right = hasScrollbar ? popupX + popupWidth - 6 : popupX + popupWidth - 1;
        return right - tlmAgentTweaks$THINKING_BTN_SIZE;
    }

    @Unique
    private static int tlmAgentTweaks$findEntryIndex(List<AIChatPopupAccess.Item> entries,
                                                     String siteId, String modelId) {
        for (int i = 0; i < entries.size(); i++) {
            AIChatPopupAccess.Item item = entries.get(i);
            if (!item.header() && Objects.equals(item.site(), siteId) && Objects.equals(item.model(), modelId)) {
                return i;
            }
        }
        return -1;
    }
}
