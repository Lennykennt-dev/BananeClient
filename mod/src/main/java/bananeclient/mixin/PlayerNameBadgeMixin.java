/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.mixin;

import bananeclient.Badges;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Banana-Badge vor dem Namen ueber dem Kopf (nur in der eigenen Spielanzeige, nie auf dem Server). */
@Mixin(Player.class)
public abstract class PlayerNameBadgeMixin {
	@Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true)
	private void bananeclient$badge(CallbackInfoReturnable<Component> cir) {
		Player self = (Player) (Object) this;
		if (!self.level().isClientSide()) return;
		cir.setReturnValue(Badges.decorate(self.getUUID(), cir.getReturnValue(), false));
	}
}
