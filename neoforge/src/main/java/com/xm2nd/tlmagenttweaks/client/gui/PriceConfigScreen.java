package com.xm2nd.tlmagenttweaks.client.gui;

import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.button.FlatColorButton;
import com.xm2nd.tlmagenttweaks.network.PriceDeniedPayload;
import com.xm2nd.tlmagenttweaks.network.PriceTablePayload;
import com.xm2nd.tlmagenttweaks.network.RequestPriceTablePayload;
import com.xm2nd.tlmagenttweaks.network.SaveModelPricePayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 模型价格编辑屏（仅管理员，服务端会二次鉴权）。
 * <p>
 * 固定站点 + 固定模型，只配置这一个模型的输入/输出/缓存命中/缓存写入价格；
 * 站点/模型是否存在、文件保护、权限和落盘结果均由服务端判断并按请求 UUID 回包。
 */
@OnlyIn(Dist.CLIENT)
public class PriceConfigScreen extends Screen {

    private static final String[] CURRENCIES = {"cny", "usd"};
    private static final int PANEL_WIDTH = 400;
    private static final int PANEL_HEIGHT = 260;
    private static final int CONTENT_MARGIN = 20;
    private static final int ROW_HEIGHT = 18;
    private static final int BOX_WIDTH = 110;
    private static final int BOX_START_OFFSET = 96;
    private static final int UNIT_Y_OFFSET = 80;
    private static final int STATUS_TOP_OFFSET = 172;

    private static final int COLOR_ERROR = 0xFFFF7777;
    private static final int COLOR_WAIT = 0xFFAAAAAA;
    private static final int COLOR_SUCCESS = 0xFF66FF66;
    private static final int COLOR_WARNING = 0xFFFFCC55;

    private static final String[] FIELD_KEYS = {
            "gui.tlm_agent_tweaks.price.input",
            "gui.tlm_agent_tweaks.price.output",
            "gui.tlm_agent_tweaks.price.cache_read",
            "gui.tlm_agent_tweaks.price.cache_write"
    };

    /** 本页加载与编辑状态，只由匹配本页请求的响应和本地输入驱动 */
    private enum PageState {
        WAITING_LOAD,
        EDITABLE,
        DENIED,
        INVALID_MODEL,
        LOAD_BLOCKED,
        QUERY_FAILED
    }

    private enum Operation {
        QUERY,
        SAVE,
        CLEAR
    }

    /** 当前唯一未完成请求；写操作固定目标币种，避免响应到达时按当前选中币种猜测 */
    private record PendingRequest(UUID requestId, Operation operation, String currency) {
    }

    private final Screen parent;
    private final String siteId;
    private final String model;

    private int currencyIndex;
    private int panelLeft;
    private int panelRight;
    private int panelTop;
    private int panelBottom;

    private FlatColorButton currencyButton;
    private FlatColorButton saveButton;
    private FlatColorButton clearButton;
    private final EditBox[] priceBoxes = new EditBox[4];

    private PageState pageState = PageState.WAITING_LOAD;
    private PendingRequest pendingRequest;
    private boolean initialQuerySent;
    /** CNY、USD 各四项原始输入文本，切换币种、resize 与写盘失败均保留 */
    private final String[][] drafts = {
            new String[]{"", "", "", ""},
            new String[]{"", "", "", ""}
    };
    /** 区分程序回填与用户输入，避免回填某项时覆盖其余草稿 */
    private boolean applyingProgrammaticValue;
    /** 当前服务端整表是否仍有未写入文件的更改 */
    private boolean hasUnsavedChanges;

    private Component notice;
    private int noticeColor = COLOR_ERROR;
    private boolean noticeTransient;
    private long noticeTimestamp = -1;

    public PriceConfigScreen(String siteId, String model, Screen parent) {
        super(Component.translatable("gui.tlm_agent_tweaks.price.title"));
        this.siteId = siteId == null ? "" : siteId;
        this.model = model == null ? "" : model;
        this.parent = parent;
    }

    @Override
    protected void init() {
        // 同一页面实例只发一次初始查询；先建立加载状态、草稿和 UUID，再发送请求
        if (!this.initialQuerySent) {
            this.initialQuerySent = true;
            this.pageState = PageState.WAITING_LOAD;
            this.hasUnsavedChanges = false;
            UUID requestId = UUID.randomUUID();
            this.pendingRequest = new PendingRequest(requestId, Operation.QUERY, null);
            PacketDistributor.sendToServer(new RequestPriceTablePayload(requestId, this.siteId, this.model));
        }
        if (this.font == null) {
            return;
        }

        // resize 重建前同步当前输入到本页草稿，不重置待处理操作或重新查询
        captureCurrentDraft();

        int panelWidth = Math.min(PANEL_WIDTH, Math.max(220, this.width - 24));
        int panelHeight = Math.min(PANEL_HEIGHT, Math.max(200, this.height - 20));
        this.panelLeft = (this.width - panelWidth) / 2;
        this.panelRight = this.panelLeft + panelWidth;
        this.panelTop = Math.max(6, (this.height - panelHeight) / 2);
        this.panelBottom = this.panelTop + panelHeight;

        int contentLeft = this.panelLeft + CONTENT_MARGIN;
        int contentRight = this.panelRight - CONTENT_MARGIN;

        // 货币独立顶行：仅在本页已加载且无待处理操作时允许切换
        this.currencyButton = this.addRenderableWidget(new FlatColorButton(
                contentRight - 100, this.panelTop + 58, 100, 18,
                Component.translatable("gui.tlm_agent_tweaks.price.currency." + currentCurrency()),
                b -> {
                    if (this.pageState != PageState.EDITABLE || this.pendingRequest != null) {
                        return;
                    }
                    captureCurrentDraft();
                    this.currencyIndex = (this.currencyIndex + 1) % CURRENCIES.length;
                    applyDraftsToBoxes();
                    updateCurrencyButton();
                }));

        // 四行价格：输入 / 输出 / 缓存命中 / 缓存写入；64 长度避免完整 double 表示被截断
        int boxX = contentRight - BOX_WIDTH;
        for (int i = 0; i < 4; i++) {
            EditBox box = new EditBox(this.font, boxX, this.panelTop + BOX_START_OFFSET + i * ROW_HEIGHT,
                    BOX_WIDTH, 16, Component.translatable(FIELD_KEYS[i]));
            box.setMaxLength(64);
            final int index = i;
            box.setResponder(text -> {
                if (!this.applyingProgrammaticValue) {
                    this.drafts[this.currencyIndex][index] = text;
                }
            });
            this.priceBoxes[i] = box;
            this.addRenderableWidget(box);
        }
        applyDraftsToBoxes();

        // 右上角关闭按钮
        this.addRenderableWidget(new FlatColorButton(
                this.panelRight - 24, this.panelTop + 10, 16, 16,
                Component.literal("×"), b -> this.onClose()));

        // 左下角清除价格，右下角保存
        this.clearButton = this.addRenderableWidget(new FlatColorButton(
                contentLeft, this.panelBottom - 28, 80, 18,
                Component.translatable("gui.tlm_agent_tweaks.price.clear"), b -> save(true)));
        this.saveButton = this.addRenderableWidget(new FlatColorButton(
                contentRight - 80, this.panelBottom - 28, 80, 18,
                Component.translatable("gui.tlm_agent_tweaks.price.save"), b -> save(false)));
        updateCurrencyButton();
        updateControls();
    }

    private String currentCurrency() {
        return CURRENCIES[this.currencyIndex];
    }

    private static int currencyIndexOf(String currency) {
        for (int i = 0; i < CURRENCIES.length; i++) {
            if (CURRENCIES[i].equals(currency)) {
                return i;
            }
        }
        return 0;
    }

    private void updateCurrencyButton() {
        if (this.currencyButton != null) {
            this.currencyButton.setMessage(
                    Component.translatable("gui.tlm_agent_tweaks.price.currency." + currentCurrency()));
        }
    }

    private void captureCurrentDraft() {
        if (this.priceBoxes[0] == null) {
            return;
        }
        for (int i = 0; i < 4; i++) {
            if (this.priceBoxes[i] != null) {
                this.drafts[this.currencyIndex][i] = this.priceBoxes[i].getValue();
            }
        }
    }

    /** 将当前选中币种的草稿恢复到输入框，不触发草稿覆写 */
    private void applyDraftsToBoxes() {
        if (this.priceBoxes[0] == null) {
            return;
        }
        this.applyingProgrammaticValue = true;
        try {
            for (int i = 0; i < 4; i++) {
                if (this.priceBoxes[i] != null) {
                    this.priceBoxes[i].setValue(this.drafts[this.currencyIndex][i]);
                }
            }
        } finally {
            this.applyingProgrammaticValue = false;
        }
    }

    /** 同时设置编辑与活动状态，阻止禁用期间的输入、粘贴与焦点编辑 */
    private void updateControls() {
        boolean editableNow = this.pageState == PageState.EDITABLE && this.pendingRequest == null;
        for (EditBox box : this.priceBoxes) {
            if (box != null) {
                box.setEditable(editableNow);
                box.active = editableNow;
                if (!editableNow) {
                    box.setFocused(false);
                }
            }
        }
        if (this.saveButton != null) {
            this.saveButton.active = editableNow;
        }
        if (this.clearButton != null) {
            this.clearButton.active = editableNow;
        }
        if (this.currencyButton != null) {
            this.currencyButton.active = editableNow;
        }
    }

    /** 用 Double.toString 无损回填已存单价；未配置币种保持四个空字符串 */
    private void initializeDraftsFromSnapshot(Map<String, Map<String, Map<String, double[]>>> table) {
        for (int c = 0; c < CURRENCIES.length; c++) {
            double[] prices = priceFromSnapshot(table, CURRENCIES[c]);
            for (int i = 0; i < 4; i++) {
                this.drafts[c][i] = prices == null ? "" : Double.toString(prices[i]);
            }
        }
    }

    private double[] priceFromSnapshot(Map<String, Map<String, Map<String, double[]>>> table, String currency) {
        if (table == null) {
            return null;
        }
        Map<String, Map<String, double[]>> byModel = table.get(this.siteId);
        if (byModel == null) {
            return null;
        }
        Map<String, double[]> byCurrency = byModel.get(this.model);
        if (byCurrency == null) {
            return null;
        }
        double[] prices = byCurrency.get(currency);
        return prices != null && prices.length == 4 ? prices : null;
    }

    private void save(boolean clear) {
        // 只有本次查询已完成且无其他未完成操作时才允许写；直接调用也不会在加载中发包
        if (this.pageState != PageState.EDITABLE || this.pendingRequest != null) {
            return;
        }
        captureCurrentDraft();
        String currency = currentCurrency();
        double[] values = new double[4];
        if (!clear) {
            for (int i = 0; i < 4; i++) {
                String text = this.drafts[this.currencyIndex][i].trim();
                try {
                    // 留空视为 0（未计价的部分）
                    values[i] = text.isEmpty() ? 0 : Double.parseDouble(text);
                    if (values[i] < 0 || Double.isNaN(values[i]) || Double.isInfinite(values[i])) {
                        throw new NumberFormatException();
                    }
                } catch (NumberFormatException e) {
                    showNotice(Component.translatable("gui.tlm_agent_tweaks.price.bad_number"), COLOR_ERROR, false);
                    return;
                }
            }
        }
        UUID requestId = UUID.randomUUID();
        this.pendingRequest = new PendingRequest(requestId, clear ? Operation.CLEAR : Operation.SAVE, currency);
        this.notice = null;
        updateControls();
        PacketDistributor.sendToServer(new SaveModelPricePayload(
                requestId, this.siteId, this.model, currency, values, clear));
    }

    /** 消费匹配本页待处理请求的价格结果包（由 ClientPacketHandlers 在主线程转发） */
    public void tlmAgentTweaks$onPriceTable(PriceTablePayload payload) {
        PendingRequest pending = this.pendingRequest;
        if (pending == null || !pending.requestId().equals(payload.requestId())) {
            return;
        }
        this.pendingRequest = null;
        this.hasUnsavedChanges = payload.hasUnsavedChanges();
        int code = payload.resultCode();

        if (pending.operation() == Operation.QUERY) {
            switch (code) {
                case PriceTablePayload.LOADED -> {
                    // 仅首次成功查询用快照初始化两个币种草稿，不从全局缓存读取
                    initializeDraftsFromSnapshot(payload.table());
                    this.pageState = PageState.EDITABLE;
                    this.notice = null;
                    applyDraftsToBoxes();
                }
                case PriceTablePayload.INVALID_MODEL -> {
                    this.pageState = PageState.INVALID_MODEL;
                    this.notice = null;
                }
                case PriceTablePayload.BLOCKED_LOAD_FAILURE -> {
                    this.pageState = PageState.LOAD_BLOCKED;
                    this.notice = null;
                }
                default -> {
                    this.pageState = PageState.QUERY_FAILED;
                    this.notice = null;
                }
            }
        } else if (code == PriceTablePayload.SAVED && pending.operation() == Operation.SAVE) {
            this.pageState = PageState.EDITABLE;
            // 只刷新本次提交币种的草稿；另一币种的未提交草稿原样保留
            int targetIndex = currencyIndexOf(pending.currency());
            double[] prices = priceFromSnapshot(payload.table(), pending.currency());
            for (int i = 0; i < 4; i++) {
                this.drafts[targetIndex][i] = prices == null ? "" : Double.toString(prices[i]);
            }
            if (this.currencyIndex == targetIndex) {
                applyDraftsToBoxes();
            }
            showNotice(Component.translatable("message.tlm_agent_tweaks.price.saved", this.model),
                    COLOR_SUCCESS, true);
        } else if (code == PriceTablePayload.CLEARED && pending.operation() == Operation.CLEAR) {
            this.pageState = PageState.EDITABLE;
            // 仅清空本次目标币种的草稿和输入框，不写成 "0"，也不影响另一币种
            int targetIndex = currencyIndexOf(pending.currency());
            for (int i = 0; i < 4; i++) {
                this.drafts[targetIndex][i] = "";
            }
            if (this.currencyIndex == targetIndex) {
                applyDraftsToBoxes();
            }
            showNotice(Component.translatable("message.tlm_agent_tweaks.price.cleared", this.model),
                    COLOR_SUCCESS, true);
        } else {
            switch (code) {
                case PriceTablePayload.INVALID_MODEL -> {
                    this.pageState = PageState.INVALID_MODEL;
                    this.notice = null;
                }
                case PriceTablePayload.BLOCKED_LOAD_FAILURE -> {
                    this.pageState = PageState.LOAD_BLOCKED;
                    this.notice = null;
                }
                case PriceTablePayload.WRITE_FAILED -> {
                    // 保留两个币种的原始草稿，不用失败后的服务端内存值覆盖表单
                    this.pageState = PageState.EDITABLE;
                    showNotice(Component.translatable("message.tlm_agent_tweaks.price.write_failed"),
                            COLOR_ERROR, false);
                }
                default -> {
                    // INVALID_REQUEST 或其他非预期写结果：保留草稿并恢复编辑，供用户修正
                    this.pageState = PageState.EDITABLE;
                    showNotice(Component.translatable("message.tlm_agent_tweaks.price.invalid_request"),
                            COLOR_ERROR, false);
                }
            }
        }
        updateControls();
    }

    /** 消费匹配本页待处理请求的权限拒绝回包（由 ClientPacketHandlers 在主线程转发） */
    public void tlmAgentTweaks$onPriceDenied(PriceDeniedPayload payload) {
        PendingRequest pending = this.pendingRequest;
        if (pending == null || !pending.requestId().equals(payload.requestId())) {
            return;
        }
        this.pendingRequest = null;
        this.pageState = PageState.DENIED;
        this.notice = null;
        updateControls();
    }

    private void showNotice(Component message, int color, boolean transientNotice) {
        this.notice = message;
        this.noticeColor = color;
        this.noticeTransient = transientNotice;
        this.noticeTimestamp = System.currentTimeMillis();
    }

    private String truncate(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String suffix = "…";
        for (int i = text.length() - 1; i > 0; i--) {
            String candidate = text.substring(0, i) + suffix;
            if (this.font.width(candidate) <= maxWidth) {
                return candidate;
            }
        }
        return suffix;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics, mouseX, mouseY, partialTick);

        // 全屏灰暗遮罩 + 深灰居中面板，与协议设置页一致
        graphics.fillGradient(0, 0, this.width, this.height, 0xC0101010, 0xC0101010);
        graphics.fillGradient(this.panelLeft, this.panelTop, this.panelRight, this.panelBottom,
                0xD0202020, 0xD0202020);

        graphics.drawCenteredString(this.font, this.title, this.width / 2, this.panelTop + 14, 0xFFF3EFE0);

        // 模型名显示在面板标题下方更低的独立位置
        Component modelLabel = Component.translatable("gui.tlm_agent_tweaks.price.model");
        int modelLabelX = this.panelLeft + CONTENT_MARGIN;
        int modelY = this.panelTop + 34;
        graphics.drawString(this.font, modelLabel, modelLabelX, modelY, 0xFF777777);
        int modelTextX = modelLabelX + this.font.width(modelLabel) + 8;
        int modelMaxWidth = Math.max(40, this.panelRight - CONTENT_MARGIN - modelTextX);
        String shownModel = this.model.isBlank() ? "—" : truncate(this.model, modelMaxWidth);
        graphics.drawString(this.font, shownModel, modelTextX, modelY,
                this.pageState == PageState.INVALID_MODEL ? COLOR_ERROR : 0xFFB8B8B8);

        // 货币行标题
        graphics.drawString(this.font, Component.translatable("gui.tlm_agent_tweaks.price.currency"),
                this.panelLeft + CONTENT_MARGIN, this.panelTop + 61, 0xFF777777);

        // 固定计价单位说明：独立一行，不随操作提示消失
        graphics.drawString(this.font, Component.translatable("gui.tlm_agent_tweaks.price.unit"),
                this.panelLeft + CONTENT_MARGIN, this.panelTop + UNIT_Y_OFFSET, 0xFF999999);

        // 四行价格字段标题
        for (int i = 0; i < 4; i++) {
            graphics.drawString(this.font, Component.translatable(FIELD_KEYS[i]),
                    this.panelLeft + CONTENT_MARGIN, this.panelTop + BOX_START_OFFSET + i * ROW_HEIGHT + 3,
                    0xFF777777);
        }

        for (Renderable renderable : this.renderables) {
            renderable.render(graphics, mouseX, mouseY, partialTick);
        }

        // 状态区：加载/等待、持久错误或原因按状态持续显示；成功提示短暂显示；未落盘警告独立持续显示
        Component mainText = null;
        int mainColor = COLOR_WAIT;
        if (this.pageState == PageState.WAITING_LOAD) {
            mainText = Component.translatable("gui.tlm_agent_tweaks.price.loading");
        } else if (this.pageState == PageState.DENIED) {
            mainText = Component.translatable("gui.tlm_agent_tweaks.price.denied");
            mainColor = COLOR_ERROR;
        } else if (this.pageState == PageState.INVALID_MODEL) {
            mainText = Component.translatable("message.tlm_agent_tweaks.price.invalid_model");
            mainColor = COLOR_ERROR;
        } else if (this.pageState == PageState.LOAD_BLOCKED) {
            mainText = Component.translatable("message.tlm_agent_tweaks.price.load_blocked");
            mainColor = COLOR_ERROR;
        } else if (this.pageState == PageState.QUERY_FAILED) {
            mainText = Component.translatable("message.tlm_agent_tweaks.price.invalid_request");
            mainColor = COLOR_ERROR;
        } else if (this.pendingRequest != null) {
            mainText = Component.translatable("gui.tlm_agent_tweaks.price.sending");
        } else if (this.notice != null) {
            if (this.noticeTransient && System.currentTimeMillis() - this.noticeTimestamp >= 2000) {
                this.notice = null;
            } else {
                mainText = this.notice;
                mainColor = this.noticeColor;
            }
        }

        int statusWidth = Math.max(60, this.panelRight - this.panelLeft - CONTENT_MARGIN * 2);
        int maxStatusBottom = this.panelBottom - 32;
        int statusY = this.panelTop + STATUS_TOP_OFFSET;
        if (mainText != null) {
            statusY = drawStatusLines(graphics, mainText, mainColor, statusY, statusWidth, maxStatusBottom) + 2;
        }
        if (this.hasUnsavedChanges && this.pageState != PageState.WAITING_LOAD) {
            drawStatusLines(graphics, Component.translatable("gui.tlm_agent_tweaks.price.unsaved_changes"),
                    COLOR_WARNING, statusY, statusWidth, maxStatusBottom);
        }

        // 长模型名悬停提示在全部控件之后绘制，多行拆分避免超出屏幕
        if (!this.model.isBlank() && this.font.width(this.model) > modelMaxWidth
                && mouseX >= modelTextX && mouseX <= modelTextX + this.font.width(shownModel)
                && mouseY >= modelY && mouseY <= modelY + 9) {
            graphics.renderTooltip(this.font,
                    this.font.split(Component.literal(this.model), Math.min(300, this.width - 16)),
                    mouseX, mouseY);
        }
    }

    private int drawStatusLines(GuiGraphics graphics, Component message, int color, int startY,
                               int maxWidth, int maxBottom) {
        List<FormattedCharSequence> lines = this.font.split(message, maxWidth);
        int y = startY;
        for (FormattedCharSequence line : lines) {
            if (y + this.font.lineHeight > maxBottom) {
                break;
            }
            graphics.drawCenteredString(this.font, line, this.width / 2, y, color);
            y += this.font.lineHeight + 1;
        }
        return y;
    }

    @Override
    public void tick() {
        updateControls();
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
