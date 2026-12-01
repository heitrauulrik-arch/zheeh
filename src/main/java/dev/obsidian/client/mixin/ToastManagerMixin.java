package dev.obsidian.client.mixin;

import dev.obsidian.client.ObsidianClient;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** autortp: Meldungen oben rechts (Toasts anderer Mods) pruefen. */
@Mixin(ToastManager.class)
public abstract class ToastManagerMixin {
    @Inject(method = "addToast", at = @At("HEAD"), require = 0)
    private void obsidian$onToast(Toast toast, CallbackInfo ci) {
        ObsidianClient.autoRtp().checkToast(toast);
    }
}
