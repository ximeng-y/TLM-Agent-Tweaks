package com.xm2nd.tlmagenttweaks.client;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;

/**
 * 客户端连接生命周期：退出连接（含退出单人世界）时清理上一连接遗留的客户端缓存。
 * 清理不依赖玩家、世界或连接对象非空，也不修改本地持久化偏好。
 */
@OnlyIn(Dist.CLIENT)
public final class ClientCacheLifecycle {

    private ClientCacheLifecycle() {
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientStatsCache.clear();
        ClientPriceCache.clear();
        ClientThinkingConfigCache.clear();
    }
}
