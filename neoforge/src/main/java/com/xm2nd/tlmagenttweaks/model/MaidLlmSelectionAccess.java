package com.xm2nd.tlmagenttweaks.model;

import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;

/**
 * 女仆 AI 数据上的临时界面选择基准。
 * <p>
 * 基准只记录最近一次发给某个玩家的实际组合，用于区分原版整包回传与有效手动改选；
 * 不参与站点解析，也不写入 TLM 存档。
 */
public interface MaidLlmSelectionAccess {
    @Nullable
    UiSelection tlmAgentTweaks$getUiSelection(UUID playerId);

    void tlmAgentTweaks$setUiSelection(UUID playerId, String siteId, String modelId);

    record UiSelection(UUID playerId, String siteId, String modelId) {
        public UiSelection {
            Objects.requireNonNull(playerId, "playerId");
            siteId = siteId == null ? "" : siteId;
            modelId = modelId == null ? "" : modelId;
        }
    }
}
