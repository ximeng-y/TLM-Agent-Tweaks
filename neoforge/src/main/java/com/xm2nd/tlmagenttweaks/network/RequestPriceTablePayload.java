package com.xm2nd.tlmagenttweaks.network;

import com.xm2nd.tlmagenttweaks.TlmAgentTweaks;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * C2S：请求当前价格页目标模型的价格表（仅管理员）。
 *
 * @param requestId 本次请求标识，用于页面匹配回包
 * @param siteId    站点 id
 * @param model     模型 id
 */
public record RequestPriceTablePayload(UUID requestId, String siteId, String model) implements CustomPacketPayload {

    public static final Type<RequestPriceTablePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(TlmAgentTweaks.MOD_ID, "request_prices"));

    public static final StreamCodec<ByteBuf, RequestPriceTablePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RequestPriceTablePayload decode(ByteBuf buf) {
            FriendlyByteBuf friendly = new FriendlyByteBuf(buf);
            UUID requestId = friendly.readUUID();
            String siteId = friendly.readUtf();
            String model = friendly.readUtf();
            return new RequestPriceTablePayload(requestId, siteId, model);
        }

        @Override
        public void encode(ByteBuf buf, RequestPriceTablePayload payload) {
            FriendlyByteBuf friendly = new FriendlyByteBuf(buf);
            friendly.writeUUID(payload.requestId);
            friendly.writeUtf(payload.siteId);
            friendly.writeUtf(payload.model);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
