package com.xm2nd.tlmagenttweaks.network;

import com.xm2nd.tlmagenttweaks.TlmAgentTweaks;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * S2C：价格查询或写操作被服务端拒绝（非管理员）。
 * <p>
 * 与 {@link PriceTablePayload} 互斥回包：客户端收到后价格缓存进入无权限状态，
 * 当前价格页按请求 UUID 匹配后给出明确提示，而不是停留在等待中。
 */
public record PriceDeniedPayload(UUID requestId) implements CustomPacketPayload {

    public static final Type<PriceDeniedPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(TlmAgentTweaks.MOD_ID, "price_denied"));

    public static final StreamCodec<ByteBuf, PriceDeniedPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public PriceDeniedPayload decode(ByteBuf buf) {
            FriendlyByteBuf friendly = new FriendlyByteBuf(buf);
            return new PriceDeniedPayload(friendly.readUUID());
        }

        @Override
        public void encode(ByteBuf buf, PriceDeniedPayload payload) {
            FriendlyByteBuf friendly = new FriendlyByteBuf(buf);
            friendly.writeUUID(payload.requestId);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
