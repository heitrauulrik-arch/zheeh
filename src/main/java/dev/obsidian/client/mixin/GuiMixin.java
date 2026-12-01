package dev.obsidian.client.mixin;

import dev.obsidian.client.ObsidianClient;
import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** autortp: Text ueber der Hotbar (Actionbar) pruefen. */
@Mixin(Gui.class)
public abstract class GuiMixin {
    @Inject(method = "setOverlayMessage", at = @At("HEAD"), require = 0)
    private void obsidian$onOverlay(Component message, boolean tinted, CallbackInfo ci) {
        if (message != null) ObsidianClient.autoRtp().checkText(message.getString());
    }
}
