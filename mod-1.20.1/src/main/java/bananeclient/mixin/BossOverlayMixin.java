/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.mixin;

import bananeclient.BananeClient;
import bananeclient.hud.VanillaMovable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.BossHealthOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.20.1: Bossleiste verschieben/ausblenden. */
@Mixin(BossHealthOverlay.class)
public abstract class BossOverlayMixin {
	@Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void bananeclient$start(GuiGraphics g, CallbackInfo ci) {
		if (!BananeClient.beginMoved(VanillaMovable.Kind.BOSSBAR, g)) ci.cancel();
	}

	@Inject(method = "render", at = @At("RETURN"))
	private void bananeclient$end(GuiGraphics g, CallbackInfo ci) {
		BananeClient.endMoved(VanillaMovable.Kind.BOSSBAR, g);
	}
}
