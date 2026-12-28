/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.mixin;

import bananeclient.modules.FreecamModule;
import bananeclient.modules.FreelookModule;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Freecam: Mausbewegung dreht die Kamera statt der Figur (wie bei der Freecam-Mod). */
@Mixin(Entity.class)
public abstract class EntityTurnMixin {
	@Inject(method = "turn", at = @At("HEAD"), cancellable = true)
	private void bananeclient$turn(double yaw, double pitch, CallbackInfo ci) {
		if (FreecamModule.turn((Entity) (Object) this, yaw, pitch)) ci.cancel();
		else if (FreelookModule.turn((Entity) (Object) this, yaw, pitch)) ci.cancel();
	}
}
