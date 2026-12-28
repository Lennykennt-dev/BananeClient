/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.mixin;

import bananeclient.BananeClient;
import bananeclient.hud.VanillaMovable;
import bananeclient.modules.EffectStatusModule;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.scores.Objective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.20.1: Vanilla-HUD-Teile verschieben/ausblenden (Effekte, Scoreboard) und eigenes Fadenkreuz.
 * In neueren Versionen erledigt das die HUD-API von Fabric.
 */
@Mixin(Gui.class)
public abstract class GuiMixin {
	@Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
	private void bananeclient$crosshair(GuiGraphics g, CallbackInfo ci) {
		if (BananeClient.customCrosshair()) {
			BananeClient.renderCrosshair(g);
			ci.cancel();
		}
	}

	@Inject(method = "renderEffects", at = @At("HEAD"), cancellable = true)
	private void bananeclient$effectsStart(GuiGraphics g, CallbackInfo ci) {
		if (!BananeClient.beginMoved(VanillaMovable.Kind.EFFECTS, g)) ci.cancel();
	}

	@Inject(method = "renderEffects", at = @At("RETURN"))
	private void bananeclient$effectsEnd(GuiGraphics g, CallbackInfo ci) {
		EffectStatusModule.render(g);
		BananeClient.endMoved(VanillaMovable.Kind.EFFECTS, g);
	}

	@Inject(method = "displayScoreboardSidebar", at = @At("HEAD"), cancellable = true)
	private void bananeclient$scoreStart(GuiGraphics g, Objective objective, CallbackInfo ci) {
		if (!BananeClient.beginMoved(VanillaMovable.Kind.SCOREBOARD, g)) ci.cancel();
	}

	@Inject(method = "displayScoreboardSidebar", at = @At("RETURN"))
	private void bananeclient$scoreEnd(GuiGraphics g, Objective objective, CallbackInfo ci) {
		BananeClient.endMoved(VanillaMovable.Kind.SCOREBOARD, g);
	}
}
