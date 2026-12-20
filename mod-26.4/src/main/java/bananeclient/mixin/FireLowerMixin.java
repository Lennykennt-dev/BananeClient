/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.mixin;

import bananeclient.modules.LowerModule;
import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * "Tiefer stellen": Flammen beim Brennen tiefer. Ab 26.x heisst die Methode submitFire (statisch,
 * wie bei der Mod "Low Fire Reborn" fuer 26.2). Ziel per Name: fehlt sie, passiert einfach nichts.
 */
@Pseudo
@Mixin(targets = "net.minecraft.client.renderer.ScreenEffectRenderer")
public abstract class FireLowerMixin {
	@ModifyVariable(method = "submitFire", at = @At("HEAD"), argsOnly = true)
	private static PoseStack bananeclient$lower(PoseStack pose) {
		LowerModule.pushFire(pose);
		return pose;
	}

	@Inject(method = "submitFire", at = @At("RETURN"))
	private static void bananeclient$restore(CallbackInfo ci) {
		LowerModule.popFire();
	}
}
