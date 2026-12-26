package com.xm2nd.tlmagenttweaks.model;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.MaidAIChatManager;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.site.AvailableSites;
import com.github.tartaricacid.touhoulittlemaid.ai.service.SupportModelSelect;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.DefaultLLMSite;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.LLMSite;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.openai.LLMOpenAISite;
import net.minecraft.nbt.CompoundTag;
import org.apache.commons.lang3.StringUtils;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 按女仆保存的 LLM 偏好解析本次实际使用的站点与模型。
 * <p>
 * 偏好字段仍由 TLM 原有 NBT 保存，本类只做即时解析，不缓存，也不把兜底结果写回存档。
 */
public final class MaidLlmRouting {
    private static final String AI_CHAT_TAG = "MaidAIChat";
    private static final String LLM_SITE_TAG = "LLMSite";
    private static final String LLM_MODEL_TAG = "LLMModel";

    private MaidLlmRouting() {
    }

    /**
     * 一次解析结果。无候选由返回 {@code null} 表示；固定模型站点合法使用空模型名。
     */
    public record Selection(LLMSite site, String model) {
        public Selection {
            Objects.requireNonNull(site, "site");
            model = model == null ? StringUtils.EMPTY : model;
        }
    }

    public static Selection resolve(String preferredSiteId, String preferredModelId) {
        String effectivePreferredSite = StringUtils.isBlank(preferredSiteId)
                ? DefaultLLMSite.DEEPSEEK.id() : preferredSiteId;
        LLMSite preferredSite = AvailableSites.getLLMSite(effectivePreferredSite);
        if (preferredSite != null && preferredSite.enabled()
                && !isUnconfiguredDefaultDeepSeek(preferredSite)) {
            Selection selection = preferredSelection(preferredSite, preferredModelId);
            if (selection != null) {
                return selection;
            }
        }

        for (LLMSite candidate : AvailableSites.LLM_SITES.values()) {
            if (candidate == null || !candidate.enabled() || isUnconfiguredDefaultDeepSeek(candidate)) {
                continue;
            }
            if (candidate instanceof SupportModelSelect select) {
                String model = firstModel(select);
                if (StringUtils.isNotBlank(model)) {
                    return new Selection(candidate, model);
                }
            }
            // 固定模型站点只能作为玩家自己选择的偏好，不参与跨站点兜底。
        }
        return null;
    }

    public static String modelForSite(LLMSite site, String preferredSiteId, String preferredModelId) {
        if (site == null || !(site instanceof SupportModelSelect select)) {
            return StringUtils.EMPTY;
        }
        Map<String, String> models = select.models();
        if (models == null || models.isEmpty()) {
            return StringUtils.EMPTY;
        }
        String effectivePreferredSite = StringUtils.isBlank(preferredSiteId)
                ? DefaultLLMSite.DEEPSEEK.id() : preferredSiteId;
        if (site.id().equals(effectivePreferredSite)
                && StringUtils.isNotBlank(preferredModelId)
                && models.containsKey(preferredModelId)) {
            return preferredModelId;
        }
        String fallback = firstModel(select);
        return fallback == null ? StringUtils.EMPTY : fallback;
    }

    /**
     * 已持有的客户端仍可发送：站点启用且具备发送请求所需的有效模型。
     */
    public static boolean isUsableClientSite(LLMSite site) {
        if (site == null) {
            return false;
        }
        // client 直接绑定创建时的站点对象；删除或保存替换后，同 ID 的新对象也不得沿用旧 URL/凭据。
        LLMSite registered = AvailableSites.getLLMSite(site.id());
        if (registered != site || !site.enabled()) {
            return false;
        }
        return !(site instanceof SupportModelSelect select) || StringUtils.isNotBlank(firstModel(select));
    }

    /**
     * 服务端只接受 UI 中明确存在、当前仍启用的组合，不把无效输入经兜底后当成玩家选择。
     */
    public static boolean isValidManualSelection(String siteId, String modelId) {
        if (StringUtils.isBlank(siteId)) {
            return false;
        }
        LLMSite site = AvailableSites.getLLMSite(siteId);
        if (site == null || !site.enabled() || isUnconfiguredDefaultDeepSeek(site)) {
            return false;
        }
        if (site instanceof SupportModelSelect select) {
            Map<String, String> models = select.models();
            return models != null && !models.isEmpty()
                    && StringUtils.isNotBlank(modelId)
                    && models.containsKey(modelId);
        }
        return StringUtils.isBlank(modelId);
    }

    /**
     * 仅投影已有界面基准，供压缩状态/结果回包复用；不会解析或更新界面基准。
     */
    public static CompoundTag projectUiSelection(CompoundTag configData, MaidAIChatManager manager, UUID playerId) {
        if (configData == null || manager == null || playerId == null
                || !((Object) manager instanceof MaidLlmSelectionAccess access)) {
            return configData;
        }
        MaidLlmSelectionAccess.UiSelection selection = access.tlmAgentTweaks$getUiSelection(playerId);
        return selection == null ? configData
                : projectSelection(configData, selection.siteId(), selection.modelId());
    }

    public static CompoundTag projectSelection(CompoundTag configData, String siteId, String modelId) {
        if (configData == null) {
            return null;
        }
        if (!configData.contains(AI_CHAT_TAG)) {
            configData.put(AI_CHAT_TAG, new CompoundTag());
        }
        CompoundTag aiChat = configData.getCompound(AI_CHAT_TAG);
        aiChat.putString(LLM_SITE_TAG, siteId == null ? StringUtils.EMPTY : siteId);
        aiChat.putString(LLM_MODEL_TAG, modelId == null ? StringUtils.EMPTY : modelId);
        return configData;
    }

    private static Selection preferredSelection(LLMSite site, String preferredModelId) {
        if (!(site instanceof SupportModelSelect select)) {
            return new Selection(site, StringUtils.EMPTY);
        }
        Map<String, String> models = select.models();
        if (models == null || models.isEmpty()) {
            return null;
        }
        if (StringUtils.isNotBlank(preferredModelId) && models.containsKey(preferredModelId)) {
            return new Selection(site, preferredModelId);
        }
        String model = firstModel(select);
        return model == null ? null : new Selection(site, model);
    }

    private static String firstModel(SupportModelSelect select) {
        for (String model : select.models().keySet()) {
            if (StringUtils.isNotBlank(model)) {
                return model;
            }
        }
        return null;
    }

    private static boolean isUnconfiguredDefaultDeepSeek(LLMSite site) {
        return site != null
                && DefaultLLMSite.DEEPSEEK.id().equals(site.id())
                && site instanceof LLMOpenAISite openAISite
                && StringUtils.isBlank(openAISite.secretKey());
    }
}
