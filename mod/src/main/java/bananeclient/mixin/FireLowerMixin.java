/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.mixin;

import bananeclient.modules.LowerModule;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * "Tiefer stellen": Flammen beim Brennen tiefer. Gleicher Ansatz wie die Mod "Low Fire Reborn":
 * bei jeder Flammen-Verschiebung noch etwas weiter nach unten schieben.
 */
@Mixin(ScreenEffectRenderer.class)
public abstract class FireLowerMixin {
	@Inject(method = "renderFire", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"))
	private static void bananeclient$lower(PoseStack pose, MultiBufferSource buffers, TextureAtlasSprite sprite, CallbackInfo ci) {
		float offset = LowerModule.fireOffset();
		if (offset > 0f) pose.translate(0f, -offset, 0f);
	}
}
