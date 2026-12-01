package dev.obsidian.client.mixin;

import dev.obsidian.client.ObsidianClient;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** autortp: Chat-Zeilen auf "Base erkannt" / "Spieler erkannt" pruefen (wie in der Mod). */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;)V", at = @At("HEAD"), require = 0)
    private void obsidian$onChat(Component message, CallbackInfo ci) {
        if (message != null) ObsidianClient.autoRtp().checkText(message.getString());
    }
}
