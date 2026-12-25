package com.xm2nd.tlmagenttweaks.network;

import com.xm2nd.tlmagenttweaks.TlmAgentTweaks;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * C2S：请求当前价格页目标模型的价格表（仅管理员）。
 *
 * @param requestId 本次请求标识，用于页面匹配回包
 * @param siteId    站点 id
 * @param model     模型 id
 */
public record RequestPriceTablePayload(UUID requestId, String siteId, String model) {

    public static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath(TlmAgentTweaks.MOD_ID, "request_prices");

    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(requestId);
        buf.writeUtf(siteId);
        buf.writeUtf(model);
    }

    public static RequestPriceTablePayload read(FriendlyByteBuf buf) {
        UUID requestId = buf.readUUID();
        String siteId = buf.readUtf();
        String model = buf.readUtf();
        return new RequestPriceTablePayload(requestId, siteId, model);
    }
}
