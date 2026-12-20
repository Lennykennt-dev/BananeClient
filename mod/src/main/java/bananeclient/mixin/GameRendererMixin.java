/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.mixin;

import bananeclient.hud.WaypointRenderer;
import bananeclient.modules.FreecamModule;
import bananeclient.modules.ZoomModule;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Teilt das Sichtfeld fuer den Zoom (gleicher Ansatz wie die Zoom-Mod "Zoomify" fuer 1.21.11). */
@Mixin(GameRenderer.class)
public class GameRendererMixin {
	@Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
	private void bananeclient$zoom(Camera camera, float partialTick, boolean useFovSetting, CallbackInfoReturnable<Float> cir) {
		float divisor = ZoomModule.divisor();
		if (divisor > 1.0001f) cir.setReturnValue(cir.getReturnValueF() / divisor);
		// Sichtfeld der Welt (nicht der Hand) fuer die Wegpunkt-Markierungen merken
		if (useFovSetting) {
			WaypointRenderer.fov = cir.getReturnValueF();
			// Freecam: Kamera-Blickrichtung jedes Bild nachfuehren (auch mit F1)
			FreecamModule.frame();
		}
	}
}
