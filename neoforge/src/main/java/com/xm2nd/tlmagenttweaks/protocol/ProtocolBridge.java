package com.xm2nd.tlmagenttweaks.protocol;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.openai.LLMOpenAISite;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.xm2nd.tlmagenttweaks.common.protocol.DecodedResponse;
import com.xm2nd.tlmagenttweaks.common.protocol.ProtocolConversationScope;
import com.xm2nd.tlmagenttweaks.common.protocol.ProtocolException;
import com.xm2nd.tlmagenttweaks.common.protocol.ProtocolRequestEncoder;
import com.xm2nd.tlmagenttweaks.common.protocol.ProtocolResponseDecoder;
import com.xm2nd.tlmagenttweaks.common.protocol.ProtocolUrls;
import com.xm2nd.tlmagenttweaks.common.protocol.SiteProtocol;
import com.xm2nd.tlmagenttweaks.common.protocol.UrlMode;
import com.xm2nd.tlmagenttweaks.common.thinking.ModelThinkingConfig;
import com.xm2nd.tlmagenttweaks.common.thinking.ThinkingChoice;
import com.xm2nd.tlmagenttweaks.common.thinking.ThinkingRequestApplier;
import com.xm2nd.tlmagenttweaks.common.thinking.ThinkingSliderOptions;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * NeoForge 侧协议桥接：把 common 纯 Java 编解码器接到 TLM 的站点/HTTP 生命周期。
 */
public final class ProtocolBridge {
    public static final String ANTHROPIC_VERSION = "2023-06-01";

    private static final Gson GSON = new Gson();
    /** 站点 URL 非法时返回的安全占位地址，仅用于完成请求对象构造，不得进入实际发送路径。 */
    private static final URI INVALID_URL_PLACEHOLDER = URI.create("http://127.0.0.1/");
    private static final Map<LLMCallback, ProtocolException> REQUEST_ERRORS =
            Collections.synchronizedMap(new WeakHashMap<>());
    /** 本轮请求是否注入过思考参数：失败侧据此决定是否给出思考设置的预设提示。 */
    private static final Map<LLMCallback, Boolean> THINKING_APPLIED =
            Collections.synchronizedMap(new WeakHashMap<>());

    private ProtocolBridge() {
    }

    public static SiteProtocol protocolOf(LLMOpenAISite site) {
        if (site instanceof ProtocolLLMSite protocolSite) {
            return protocolSite.protocol();
        }
        return SiteProtocol.CHAT_COMPLETIONS;
    }

    public static UrlMode urlModeOf(LLMOpenAISite site) {
        if (site instanceof ProtocolLLMSite protocolSite) {
            return protocolSite.urlMode();
        }
        return UrlMode.EXACT;
    }

    public static LLMOpenAISite withProtocol(LLMOpenAISite site, SiteProtocol protocol, UrlMode urlMode) {
        return withProtocol(site, protocol, urlMode,
                site instanceof ProtocolLLMSite protocolSite ? protocolSite.thinkingConfigs() : Map.of());
    }

    public static LLMOpenAISite withProtocol(LLMOpenAISite site, SiteProtocol protocol, UrlMode urlMode,
                                             Map<String, ModelThinkingConfig> thinkingConfigs) {
        if (site == null) {
            return null;
        }
        SiteProtocol resolvedProtocol = protocol == null ? protocolOf(site) : protocol;
        UrlMode resolvedMode = urlMode == null ? urlModeOf(site) : urlMode;
        Map<String, ModelThinkingConfig> resolvedThinking = thinkingConfigs == null
                ? Map.of() : thinkingConfigs;
        if (site instanceof ProtocolLLMSite protocolSite
                && protocolSite.protocol() == resolvedProtocol
                && protocolSite.urlMode() == resolvedMode
                && protocolSite.thinkingConfigs().equals(resolvedThinking)) {
            return site;
        }
        return new ProtocolLLMSite(site.id(), site.icon(), site.url(), site.enabled(), site.secretKey(),
                site.hasThinkingField(), Map.copyOf(site.headers()), Map.copyOf(site.modelEntries()),
                resolvedProtocol, resolvedMode, resolvedThinking);
    }

    public static String encodeBody(LLMOpenAISite site, Gson gson, Object canonicalRequest, LLMCallback callback) {
        String canonicalJson = gson.toJson(canonicalRequest);
        SiteProtocol protocol = protocolOf(site);
        ThinkingChoice choice = resolveThinkingChoice(site, callback, requestModel(canonicalJson));
        if (protocol == SiteProtocol.CHAT_COMPLETIONS) {
            return choice == null ? canonicalJson : rewriteBody(protocol, canonicalJson, callback, choice);
        }
        try {
            JsonObject canonical = JsonParser.parseString(canonicalJson).getAsJsonObject();
            String encoded = ProtocolRequestEncoder.encodeToString(protocol, canonical,
                    ProtocolMetadataPersistence.store(), conversationScope(callback, site));
            return choice == null ? encoded : rewriteBody(protocol, encoded, callback, choice);
        } catch (ProtocolException | RuntimeException e) {
            failRequest(callback, toProtocolException("Failed to encode LLM request", e));
            // 真正的异常会在 sendAsync redirect 处作为 failedFuture 交给原 handle。
            return "{}";
        }
    }

    /**
     * 汇总该次请求的思考决定：未配置模型思考项时返回 {@code null}；
     * 有匹配当前模型的有效存档时直接应用；无有效存档且管理员设为不可开关加唯一非
     * {@code default} 档位时直接生效该唯一档位，其余情况保持 TLM 原样。
     */
    private static ThinkingChoice resolveThinkingChoice(LLMOpenAISite site, LLMCallback callback, String model) {
        if (!(site instanceof ProtocolLLMSite protocolSite) || callback == null
                || callback.getMaid() == null) {
            return null;
        }
        ModelThinkingConfig config = protocolSite.thinkingConfigs().get(model);
        if (config == null || !config.configured()) {
            return null;
        }
        MaidThinkingChoiceStore.Stored stored = MaidThinkingChoiceStore.read(callback.getMaid());
        ThinkingChoice matched = stored != null && stored.siteId().equals(site.id()) && stored.modelId().equals(model)
                ? stored.choice()
                : null;
        return ThinkingSliderOptions.resolveEffectiveChoice(config, matched);
    }

    private static String requestModel(String canonicalJson) {
        try {
            JsonObject canonical = JsonParser.parseString(canonicalJson).getAsJsonObject();
            if (!canonical.has("model") || !canonical.get("model").isJsonPrimitive()
                    || !canonical.getAsJsonPrimitive("model").isString()) {
                return "";
            }
            return canonical.get("model").getAsString();
        } catch (RuntimeException ignored) {
            // 编码阶段仍走原有错误处理；模型缺失时本轮不注入思考参数。
            return "";
        }
    }

    /**
     * 把思考决定写进最终请求体；写入成功时登记标记，供失败侧的预设提示判定使用。
     */
    private static String rewriteBody(SiteProtocol protocol, String json, LLMCallback callback,
                                      ThinkingChoice choice) {
        try {
            JsonObject body = JsonParser.parseString(json).getAsJsonObject();
            boolean written = ThinkingRequestApplier.apply(protocol, body, choice);
            if (written) {
                synchronized (THINKING_APPLIED) {
                    THINKING_APPLIED.put(callback, Boolean.TRUE);
                }
            }
            // apply 返回 false 时遗留字段的清除仍然生效：hasThinkingField 站点上 TLM 会给
            // 每个请求强制注入 thinking disabled，不得压过玩家的思考选择；无遗留字段时
            // 重新序列化与原串内容等价。
            return GSON.toJson(body);
        } catch (RuntimeException e) {
            // 思考注入失败不阻断请求，保持编码器产物原样发出。
            return json;
        }
    }

    /**
     * 本轮请求是否注入过思考参数；只读不清理，回调对象被回收后条目随之失效。
     */
    public static boolean thinkingApplied(LLMCallback callback) {
        if (callback == null) {
            return false;
        }
        synchronized (THINKING_APPLIED) {
            return THINKING_APPLIED.containsKey(callback);
        }
    }

    /**
     * 从站点原始地址得到最终请求 URI；解析失败时登记错误并返回占位 URI，
     * 由 sendAsync 消费错误后转为失败 Future，不在此直接触发回调。
     */
    public static URI resolveUri(LLMOpenAISite site, String rawUrl, LLMCallback callback) {
        SiteProtocol protocol = protocolOf(site);
        UrlMode urlMode = urlModeOf(site);
        try {
            return ProtocolUrls.resolve(protocol, urlMode, rawUrl);
        } catch (ProtocolException e) {
            failRequest(callback, e);
            return INVALID_URL_PLACEHOLDER;
        }
    }

    public static HttpRequest.Builder applyAuthorization(HttpRequest.Builder builder, SiteProtocol protocol,
                                                         String apiKey) {
        if (protocol == SiteProtocol.ANTHROPIC_MESSAGES) {
            builder.header("x-api-key", apiKey == null ? "" : apiKey);
            builder.header("anthropic-version", ANTHROPIC_VERSION);
        } else {
            builder.header("Authorization", "Bearer " + (apiKey == null ? "" : apiKey));
        }
        return builder;
    }

    public static HttpRequest.Builder applyAuthorizationHeader(HttpRequest.Builder builder, SiteProtocol protocol,
                                                              String originalHeaderValue) {
        if (protocol != SiteProtocol.ANTHROPIC_MESSAGES) {
            return builder.header("Authorization", originalHeaderValue);
        }
        String prefix = "Bearer ";
        String apiKey = originalHeaderValue != null && originalHeaderValue.startsWith(prefix)
                ? originalHeaderValue.substring(prefix.length()) : originalHeaderValue;
        return applyAuthorization(builder, protocol, apiKey);
    }

    public static void failRequest(LLMCallback callback, ProtocolException error) {
        if (callback == null || error == null) {
            return;
        }
        synchronized (REQUEST_ERRORS) {
            if (!REQUEST_ERRORS.containsKey(callback)) {
                REQUEST_ERRORS.put(callback, error);
            }
        }
    }

    public static ProtocolException consumeRequestError(LLMCallback callback) {
        if (callback == null) {
            return null;
        }
        synchronized (REQUEST_ERRORS) {
            return REQUEST_ERRORS.remove(callback);
        }
    }

    public static ProtocolConversationScope conversationScope(LLMCallback callback, LLMOpenAISite site) {
        String ownerId = callback != null && callback.getMaid() != null
                ? callback.getMaid().getUUID().toString()
                : "callback-" + System.identityHashCode(callback);
        String siteId = site == null || site.id() == null ? "" : site.id();
        return new ProtocolConversationScope(ownerId, siteId, protocolOf(site));
    }

    public static boolean isNormalized(HttpResponse<?> response) {
        return response instanceof ProtocolHttpResponse protocolResponse
                && protocolResponse.isProtocolNormalized();
    }

    public static HttpResponse<String> normalizeResponse(LLMOpenAISite site, HttpResponse<String> response,
                                                         LLMCallback callback) throws ProtocolException {
        if (response == null || site == null || isNormalized(response)) {
            return response;
        }
        SiteProtocol protocol = protocolOf(site);
        if (protocol == SiteProtocol.CHAT_COMPLETIONS) {
            return response;
        }
        DecodedResponse decoded = ProtocolResponseDecoder.decode(protocol, response.body());
        if (decoded.metadataKey() != null && decoded.metadata() != null && callback != null) {
            ProtocolMetadataPersistence.store().put(conversationScope(callback, site),
                    decoded.metadataKey(), decoded.metadata());
            ProtocolMetadataPersistence.markDirty();
        }
        return new ProtocolHttpResponse(response, GSON.toJson(decoded.body()), true);
    }

    /**
     * 流式聚合成功后的统一归一化入口：与普通响应走同一套
     * {@link ProtocolResponseDecoder} 与元数据保存逻辑，只执行一次。
     *
     * @return 标记为已归一化的响应，可直接重新进入原 handle，不会再被归一化
     */
    public static HttpResponse<String> normalizeAggregated(LLMOpenAISite site, HttpResponse<String> response,
                                                           LLMCallback callback) throws ProtocolException {
        if (isNormalized(response)) {
            return response;
        }
        return normalizeResponse(site, response, callback);
    }

    private static ProtocolException toProtocolException(String message, Throwable throwable) {
        if (throwable instanceof ProtocolException protocolException) {
            return protocolException;
        }
        return new ProtocolException(message, throwable);
    }
}
