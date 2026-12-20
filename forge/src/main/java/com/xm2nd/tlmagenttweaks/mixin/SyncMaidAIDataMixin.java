package com.xm2nd.tlmagenttweaks.mixin;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.MaidAIChatManager;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.network.message.ai.SyncMaidAIDataMessage;
import com.xm2nd.tlmagenttweaks.model.MaidLlmRouting;
import com.xm2nd.tlmagenttweaks.model.MaidLlmSelectionAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.apache.commons.lang3.StringUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 原版开屏同步只把本次实际生效组合投影到发包 NBT，同时记录该玩家的界面基准。
 */
@Mixin(value = SyncMaidAIDataMessage.class, remap = false)
public abstract class SyncMaidAIDataMixin {
    @Inject(method = "<init>(Lcom/github/tartaricacid/touhoulittlemaid/entity/passive/EntityMaid;"
            + "Lnet/minecraft/server/level/ServerPlayer;)V",
            at = @At("RETURN"), remap = false)
    private void tlmAgentTweaks$projectSelection(EntityMaid maid, ServerPlayer player, CallbackInfo ci) {
        MaidAIChatManager manager = maid.getAiChatManager();
        MaidLlmRouting.Selection selection = MaidLlmRouting.resolve(manager.llmSite, manager.llmModel);
        String siteId = selection == null ? StringUtils.EMPTY : selection.site().id();
        String modelId = selection == null ? StringUtils.EMPTY : selection.model();

        CompoundTag configData = ((SyncMaidAIDataMessage) (Object) this).configData();
        MaidLlmRouting.projectSelection(configData, siteId, modelId);
        ((MaidLlmSelectionAccess) (Object) manager).tlmAgentTweaks$setUiSelection(
                player.getUUID(), siteId, modelId);
    }
}
