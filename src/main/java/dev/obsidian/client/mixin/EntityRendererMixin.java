package dev.obsidian.client.mixin;

import dev.obsidian.client.module.Nametags;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Nametags: Namensschild ausblenden (eigener Name in F5/Freecam, auf Wunsch die normalen Namen anderer).
 *
 * Seit 1.21.9 entscheidet der Spieler-Renderer (AvatarRenderer) selbst ueber das Namensschild,
 * der alte Haken in LivingEntityRenderer greift bei Spielern nicht mehr. createRenderState(entity, tick)
 * ist final und wird fuer jedes Entity benutzt – hier ist der Name fertig berechnet und wird geleert.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    @Inject(method = "createRenderState(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;",
            at = @At("RETURN"), require = 0)
    private void obsidian$hideNameTag(Entity entity, float partialTick, CallbackInfoReturnable<EntityRenderState> cir) {
        if (!Nametags.hideVanilla(entity)) return;
        EntityRenderState state = cir.getReturnValue();
        if (state == null) return;
        state.nameTag = null;
        if (state instanceof AvatarRenderState avatar) avatar.scoreText = null;
    }
}
