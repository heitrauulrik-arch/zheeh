package dev.obsidian.client.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** autortp: Position des Menues auf dem Bildschirm (fuer den Klick in die Mitte von Overworld). */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
    @Accessor("leftPos")
    int obsidian$leftPos();

    @Accessor("topPos")
    int obsidian$topPos();
}
