/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.mixin;

import bananeclient.modules.FreelookModule;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Freelook: Die Kamera (3. Person hinter dir) bekommt eine eigene Blickrichtung, deine Figur behaelt ihre.
 * So siehst du dich selbst und kannst ganz normal weiterlaufen. Wände werden wie bei F5 beachtet.
 */
@Mixin(Camera.class)
public abstract class CameraFreelookMixin {
	@ModifyArg(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setRotation(FF)V"), index = 0)
	private float bananeclient$yaw(float yaw) {
		if (!FreelookModule.active()) return yaw;
		FreelookModule.markHooked();
		return FreelookModule.yaw();
	}

	@ModifyArg(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setRotation(FF)V"), index = 1)
	private float bananeclient$pitch(float pitch) {
		return FreelookModule.active() ? FreelookModule.pitch() : pitch;
	}
}
