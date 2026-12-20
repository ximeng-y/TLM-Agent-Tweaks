package com.xm2nd.tlmagenttweaks.mixin;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.MaidAIChatData;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.MaidAIChatSerializable;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.LLMSite;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.xm2nd.tlmagenttweaks.model.MaidLlmRouting;
import com.xm2nd.tlmagenttweaks.model.MaidLlmSelectionAccess;
import net.minecraft.server.level.ServerLevel;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Objects;
import java.util.UUID;

/**
 * 服务端把 TLM 原 getter 改为按当前站点配置即时选路；客户端仍走 TLM 原方法。
 */
@Mixin(value = MaidAIChatData.class, remap = false)
public abstract class MaidAIChatDataMixin implements MaidLlmSelectionAccess {
    @Unique
    private MaidLlmSelectionAccess.UiSelection tlmAgentTweaks$uiSelection;

    @Inject(method = "getLLMSite", at = @At("HEAD"), cancellable = true, remap = false)
    private void tlmAgentTweaks$resolveSite(CallbackInfoReturnable<LLMSite> cir) {
        if (!tlmAgentTweaks$isServerSide()) {
            return;
        }
        MaidLlmRouting.Selection selection = tlmAgentTweaks$resolveSelection();
        cir.setReturnValue(selection == null ? null : selection.site());
    }

    @Inject(method = "getLLMModel", at = @At("HEAD"), cancellable = true, remap = false)
    private void tlmAgentTweaks$resolveModel(CallbackInfoReturnable<String> cir) {
        if (!tlmAgentTweaks$isServerSide()) {
            return;
        }
        MaidLlmRouting.Selection selection = tlmAgentTweaks$resolveSelection();
        cir.setReturnValue(selection == null ? StringUtils.EMPTY : selection.model());
    }

    @Override
    public @Nullable UiSelection tlmAgentTweaks$getUiSelection(UUID playerId) {
        if (playerId == null || this.tlmAgentTweaks$uiSelection == null
                || !this.tlmAgentTweaks$uiSelection.playerId().equals(playerId)) {
            return null;
        }
        return this.tlmAgentTweaks$uiSelection;
    }

    @Override
    public void tlmAgentTweaks$setUiSelection(UUID playerId, String siteId, String modelId) {
        this.tlmAgentTweaks$uiSelection = new UiSelection(
                Objects.requireNonNull(playerId, "playerId"), siteId, modelId);
    }

    @Unique
    private MaidLlmRouting.Selection tlmAgentTweaks$resolveSelection() {
        MaidAIChatSerializable preferences = (MaidAIChatSerializable) (Object) this;
        return MaidLlmRouting.resolve(preferences.llmSite, preferences.llmModel);
    }

    @Unique
    private boolean tlmAgentTweaks$isServerSide() {
        EntityMaid maid = ((MaidAIChatData) (Object) this).getMaid();
        return maid != null && maid.level() instanceof ServerLevel;
    }
}
