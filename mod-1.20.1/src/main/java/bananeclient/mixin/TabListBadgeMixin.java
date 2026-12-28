/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.mixin;

import bananeclient.Badges;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Banana-Badge vor dem Namen in der Tab-Liste. */
@Mixin(PlayerTabOverlay.class)
public abstract class TabListBadgeMixin {
	@Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
	private void bananeclient$badge(PlayerInfo info, CallbackInfoReturnable<Component> cir) {
		cir.setReturnValue(Badges.decorate(info.getProfile().getId(), cir.getReturnValue(), true));
	}
}
