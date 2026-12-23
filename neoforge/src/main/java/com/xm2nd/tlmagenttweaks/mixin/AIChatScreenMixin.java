package com.xm2nd.tlmagenttweaks.mixin;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.MaidAIChatManager;
import com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid.ai.AIChatScreen;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.button.FlatColorButton;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.network.message.ai.SaveMaidAIDataPackage;
import com.xm2nd.tlmagenttweaks.TlmAgentTweaks;
import com.xm2nd.tlmagenttweaks.client.ClientThinkingConfigCache;
import com.xm2nd.tlmagenttweaks.client.gui.AIChatPopupAccess;
import com.xm2nd.tlmagenttweaks.client.gui.SelfTalkNavigationBridge;
import com.xm2nd.tlmagenttweaks.client.gui.SettingsNavigationController;
import com.xm2nd.tlmagenttweaks.client.gui.ThinkingSliderPopover;
import com.xm2nd.tlmagenttweaks.common.thinking.ModelThinkingConfig;
import com.xm2nd.tlmagenttweaks.common.thinking.ThinkingSliderOptions;
import com.xm2nd.tlmagenttweaks.network.RequestThinkingConfigPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Objects;

/**
 * 在 AI 聊天输入界面左侧按钮组末尾追加 Agent Tweaks 入口，并在 LLM 模型下拉列表中内联提供
 * 行尾 {@code 🧠} 按钮与横向方形思考滑块面板（issue #54）。
 * <p>
 * Self-Talk 已安装时保留其第 4 槽，本 mod 使用第 5 槽提供直接进入 Tweaks 的入口；
 * 接入设置导航桥后，两个入口仍共用页面切换导航。
 * <p>
 * 打开界面时向服务端请求每模型思考配置快照；点选模型行主体直接切换模型，不再弹出独立思考弹窗；
 * 仅当模型有效可选思考档位数量 ≥ 2 时在行尾显示 {@code 🧠} 按钮，点击后自动选中该模型并在列表侧边
 * 展开同风格横向思考滑块，选择档位即时保存并同步服务端。
 */
@Mixin(AIChatScreen.class)
public abstract class AIChatScreenMixin {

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

    @Inject(method = "init", at = @At("TAIL"), remap = false)
    private void tlmAgentTweaks$addTweaksEntryButton(CallbackInfo ci) {
        boolean selfTalkLoaded = ModList.get().isLoaded("maid_self_talk");
        AIChatScreen screen = (AIChatScreen) (Object) this;
        // 与 AIChatScreen.init 相同的布局参数：单装用第 4 槽，兼装 Self-Talk 用第 5 槽
        int size = 18;
        int inputX = screen.width / 2 - 165;
        int inputY = screen.height / 2 + 58;
        int slot = selfTalkLoaded ? 4 : 3;
        int leftX = inputX - 8 + slot * (size + 2);
        int y = inputY - 28;
        String tooltipKey = selfTalkLoaded && !SelfTalkNavigationBridge.isAvailable()
                ? "gui.tlm_agent_tweaks.button.legacy_settings_entry.tip"
                : "gui.tlm_agent_tweaks.button.settings_entry.tip";

        FlatColorButton button = new FlatColorButton(leftX, y, size, size,
                Component.literal("🧩"), b ->
                SettingsNavigationController.openTweaks(this.maid, screen))
                .setTooltips(tooltipKey);
        tlmAgentTweaks$addWidgetReflect(screen, button);

        // 每次打开聊天界面刷新一次思考配置快照（附带当前女仆，服务端回带其已存思考选择）；
        // 服务端站点配置变更后重开即生效
        PacketDistributor.sendToServer(new RequestThinkingConfigPayload(this.maid.getId()));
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
        Font font = Minecraft.getInstance().font;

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
                    graphics.drawString(font, this.trimToWidth(entry.label().getString(), width - 12),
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
                graphics.drawString(font, this.trimToWidth(entry.label().getString(), textMaxWidth),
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
                    int iconX = btnX + (tlmAgentTweaks$THINKING_BTN_SIZE - font.width(icon)) / 2;
                    int iconColor = (expanded || entry.selected()) ? 0xFF55FF55
                            : hoverButton ? 0xFFF3EFE0 : 0xFF989898;
                    graphics.drawString(font, icon, iconX, top + 4, iconColor, false);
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
                            int bottomLimitY = this.llmButton != null ? this.llmButton.getY() : screen.height / 2 + 30;
                            this.tlmAgentTweaks$slider.updateLayout(x, y, width, height, anchorRowTop,
                                    tlmAgentTweaks$POPUP_ROW_HEIGHT, screen.width, screen.height, bottomLimitY);
                            this.tlmAgentTweaks$slider.updateDrag(this.maid.getId(), mouseX);
                            this.tlmAgentTweaks$slider.render(graphics, font, mouseX, mouseY);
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
                    PacketDistributor.sendToServer(new SaveMaidAIDataPackage(this.maid.getId(), this.manager));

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

    /**
     * Screen.addRenderableWidget 为 protected 且定义在父类，
     * mixin 的 @Shadow 对继承方法解析不稳定，此处直接反射调用。
     * 方法名带前缀避免与同样注入 AIChatScreen 的 Self-Talk mixin
     * 的私有方法在合并时发生同名冲突。
     */
    private static void tlmAgentTweaks$addWidgetReflect(Screen screen, AbstractWidget widget) {
        try {
            Method method = Screen.class.getDeclaredMethod("addRenderableWidget", GuiEventListener.class);
            method.setAccessible(true);
            method.invoke(screen, widget);
        } catch (ReflectiveOperationException e) {
            TlmAgentTweaks.LOGGER.warn("Failed to add stats entry button to AIChatScreen", e);
        }
    }
}
