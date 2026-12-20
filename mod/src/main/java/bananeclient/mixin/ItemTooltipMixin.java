/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.mixin;

import java.util.List;
import bananeclient.modules.FoodInfoModule;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Essens-Info: Hunger- und Saettigungswerte im Tooltip (gleiche Stelle wie bei AppleSkin). */
@Mixin(ItemStack.class)
public abstract class ItemTooltipMixin {
	@Inject(method = "getTooltipLines", at = @At("RETURN"))
	private void bananeclient$food(CallbackInfoReturnable<List<Component>> cir) {
		FoodInfoModule.addTooltip((ItemStack) (Object) this, cir.getReturnValue());
	}
}
