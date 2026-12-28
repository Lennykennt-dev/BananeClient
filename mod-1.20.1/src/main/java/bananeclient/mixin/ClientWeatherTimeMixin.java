/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.mixin;

import bananeclient.modules.WeatherTimeModule;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Wetter und Tageszeit nur in der eigenen Spielanzeige ändern (Modul "Wetter & Zeit"). Optional. */
@Mixin(Level.class)
public abstract class ClientWeatherTimeMixin {
	@Inject(method = "getRainLevel", at = @At("HEAD"), cancellable = true)
	private void bananeclient$rain(float partialTick, CallbackInfoReturnable<Float> cir) {
		if (!((Object) this instanceof ClientLevel)) return;
		float v = WeatherTimeModule.rain();
		if (v >= 0f) cir.setReturnValue(v);
	}

	@Inject(method = "getThunderLevel", at = @At("HEAD"), cancellable = true)
	private void bananeclient$thunder(float partialTick, CallbackInfoReturnable<Float> cir) {
		if (!((Object) this instanceof ClientLevel)) return;
		float v = WeatherTimeModule.thunder();
		if (v >= 0f) cir.setReturnValue(v);
	}

	@Inject(method = {"getDayTime", "dayTime"}, at = @At("RETURN"), cancellable = true)
	private void bananeclient$time(CallbackInfoReturnable<Long> cir) {
		if (!((Object) this instanceof ClientLevel)) return;
		long v = WeatherTimeModule.dayTime(cir.getReturnValueJ());
		if (v >= 0) cir.setReturnValue(v);
	}
}
