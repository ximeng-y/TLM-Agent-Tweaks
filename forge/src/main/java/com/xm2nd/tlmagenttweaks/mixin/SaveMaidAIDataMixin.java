package com.xm2nd.tlmagenttweaks.mixin;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.MaidAIChatManager;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.MaidAIChatSerializable;
import com.github.tartaricacid.touhoulittlemaid.network.message.ai.SaveMaidAIDataMessage;
import com.xm2nd.tlmagenttweaks.model.MaidLlmRouting;
import com.xm2nd.tlmagenttweaks.model.MaidLlmSelectionAccess;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Objects;

/**
 * 原版保存包仍整包应用其它设置，但 LLM 两字段只有在界面基准变化且组合有效时才覆盖偏好。
 */
@Mixin(value = SaveMaidAIDataMessage.class, remap = false)
public abstract class SaveMaidAIDataMixin {
    @Redirect(method = "handle(Lcom/github/tartaricacid/touhoulittlemaid/network/message/ai/"
            + "SaveMaidAIDataMessage;Lnet/minecraft/server/level/ServerPlayer;)V",
            at = @At(value = "INVOKE",
                    target = "Lcom/github/tartaricacid/touhoulittlemaid/ai/manager/entity/"
                            + "MaidAIChatManager;copyFrom(Lcom/github/tartaricacid/touhoulittlemaid/"
                            + "ai/manager/entity/MaidAIChatSerializable;)V"),
            remap = false)
    private static void tlmAgentTweaks$applySelection(MaidAIChatManager manager,
                                                       MaidAIChatSerializable submitted,
                                                       SaveMaidAIDataMessage message,
                                                       ServerPlayer player) {
        String preferredSite = manager.llmSite;
        String preferredModel = manager.llmModel;
        String submittedSite = Objects.toString(submitted.llmSite, "");
        String submittedModel = Objects.toString(submitted.llmModel, "");

        MaidLlmSelectionAccess access = (MaidLlmSelectionAccess) (Object) manager;
        MaidLlmSelectionAccess.UiSelection selection =
                access.tlmAgentTweaks$getUiSelection(player.getUUID());
        boolean changed = selection != null
                && (!selection.siteId().equals(submittedSite) || !selection.modelId().equals(submittedModel));
        boolean accepted = changed
                && MaidLlmRouting.isValidManualSelection(submittedSite, submittedModel);

        if (accepted) {
            access.tlmAgentTweaks$setUiSelection(
                    player.getUUID(), submittedSite, submittedModel);
        } else {
            submitted.llmSite = preferredSite;
            submitted.llmModel = preferredModel;
        }
        manager.copyFrom(submitted);
    }
}
