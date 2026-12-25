package com.xm2nd.tlmagenttweaks.common.protocol;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpRequest;
import java.util.Locale;

/**
 * LLM 站点端点处理。
 * <p>
 * EXACT 模式原样保留完整端点；BASE 模式在缺少端点后缀时补全默认后缀。
 * BASE 模式下如果用户已经填了完整端点，也会保留完整端点，避免重复拼接。
 * <p>
 * 所有返回路径都经过同一最终 URI 校验：只做本地解析与 JDK 请求构造器检查，
 * 不创建 HTTP 客户端、不发请求、不解析 DNS。错误仅描述站点 URL 配置问题，
 * 不拼接完整输入地址，也不在异常链中携带可能含输入的原始异常消息。
 */
public final class ProtocolUrls {
    private ProtocolUrls() {
    }

    public static URI resolve(SiteProtocol protocol, UrlMode mode, String rawUrl) throws ProtocolException {
        if (protocol == null || mode == null) {
            throw new ProtocolException("Protocol and URL mode must not be null");
        }
        String trimmed = rawUrl == null ? "" : rawUrl.trim();
        if (trimmed.isEmpty()) {
            throw new ProtocolException("LLM site URL must not be empty");
        }

        URI uri = parse(trimmed);
        if (mode == UrlMode.EXACT) {
            return validateRequestUri(uri);
        }

        String path = uri.getRawPath();
        if (path == null || path.isEmpty()) {
            path = "/";
        }
        if (!path.startsWith("/")) {
            path = "/" + path;
        }

        path = stripTrailingSlash(path);
        String lowerPath = path.toLowerCase(Locale.ROOT);
        if (endsWithEndpoint(lowerPath, protocol)) {
            return validateRequestUri(rebuild(uri, stripTrailingSlash(path)));
        }

        String basePath = stripTrailingSlash(path);
        String resolvedPath = switch (protocol) {
            case CHAT_COMPLETIONS -> basePathWithOpenAiVersion(basePath) + "/chat/completions";
            case RESPONSES -> basePathWithOpenAiVersion(basePath) + "/responses";
            case ANTHROPIC_MESSAGES -> basePathWithAnthropicVersion(basePath) + "/messages";
        };
        return validateRequestUri(rebuild(uri, resolvedPath));
    }

    private static URI parse(String value) throws ProtocolException {
        URI uri;
        try {
            uri = new URI(value);
        } catch (URISyntaxException e) {
            // 原始异常消息会包含完整输入，不透传到异常链中。
            throw new ProtocolException("LLM site URL has invalid syntax");
        }
        if (!uri.isAbsolute() || uri.getScheme() == null) {
            throw new ProtocolException("LLM site URL must include a scheme such as http:// or https://");
        }
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new ProtocolException("LLM site URL must use the http or https scheme");
        }
        // authority 非空不代表存在可用于 HTTP 请求的主机（如端口非法时 getHost 为 null）。
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new ProtocolException("LLM site URL must include a valid host");
        }
        return uri;
    }

    /**
     * 复用 JDK 请求构造器的本地 URI 校验，确认最终地址可被 HTTP 请求构造器接受。
     */
    private static URI validateRequestUri(URI uri) throws ProtocolException {
        try {
            HttpRequest.newBuilder(uri);
            return uri;
        } catch (IllegalArgumentException e) {
            // JDK 异常消息可能包含完整 URI，不透传到异常链中。
            throw new ProtocolException("LLM site URL is not a valid HTTP request URI");
        }
    }

    private static boolean endsWithEndpoint(String lowerPath, SiteProtocol protocol) {
        String suffix = switch (protocol) {
            case CHAT_COMPLETIONS -> "/chat/completions";
            case RESPONSES -> "/responses";
            case ANTHROPIC_MESSAGES -> "/messages";
        };
        return lowerPath.equals(suffix) || lowerPath.endsWith(suffix);
    }

    private static String basePathWithOpenAiVersion(String basePath) {
        if (basePath.isEmpty() || basePath.equals("/")) {
            return "/v1";
        }
        return basePath;
    }

    private static String basePathWithAnthropicVersion(String basePath) {
        if (basePath.isEmpty() || basePath.equals("/")) {
            return "/v1";
        }
        if (basePath.toLowerCase(Locale.ROOT).endsWith("/v1")) {
            return basePath;
        }
        return basePath + "/v1";
    }

    private static String stripTrailingSlash(String path) {
        if (path.isEmpty() || path.equals("/")) {
            return path;
        }
        int end = path.length();
        while (end > 1 && path.charAt(end - 1) == '/') {
            end--;
        }
        return path.substring(0, end);
    }

    private static URI rebuild(URI original, String path) throws ProtocolException {
        StringBuilder builder = new StringBuilder();
        builder.append(original.getScheme()).append("://").append(original.getRawAuthority()).append(path);
        if (original.getRawQuery() != null && !original.getRawQuery().isEmpty()) {
            builder.append('?').append(original.getRawQuery());
        }
        try {
            return new URI(builder.toString());
        } catch (URISyntaxException e) {
            // 原始异常消息会包含构建后的完整地址，不透传到异常链中。
            throw new ProtocolException("LLM site URL cannot be resolved to a valid endpoint");
        }
    }
}
