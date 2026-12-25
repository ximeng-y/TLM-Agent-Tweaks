package com.xm2nd.tlmagenttweaks.network;

import com.xm2nd.tlmagenttweaks.TlmAgentTweaks;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * S2C：价格查询或写操作被服务端拒绝（非管理员）。
 * <p>
 * 与 {@link PriceTablePayload} 互斥回包：客户端收到后价格缓存进入无权限状态，
 * 当前价格页按请求 UUID 匹配后给出明确提示，而不是停留在等待中。
 */
public record PriceDeniedPayload(UUID requestId) {

    public static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath(TlmAgentTweaks.MOD_ID, "price_denied");

    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(requestId);
    }

    public static PriceDeniedPayload read(FriendlyByteBuf buf) {
        return new PriceDeniedPayload(buf.readUUID());
    }
}
