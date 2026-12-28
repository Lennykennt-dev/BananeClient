/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.mixin;

import bananeclient.modules.LowerModule;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** "Tiefer stellen": verschiebt das Item in der Hand (Schild, Totem, ...) in der Ich-Ansicht nach unten. */
@Mixin(ItemInHandRenderer.class)
public abstract class HandLowerMixin {
	@Inject(method = "renderItem", at = @At("HEAD"))
	private void bananeclient$lower(LivingEntity entity, ItemStack stack, ItemDisplayContext context, boolean leftHand,
			PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
		LowerModule.pushHand(pose, entity, stack);
	}

	@Inject(method = "renderItem", at = @At("RETURN"))
	private void bananeclient$restore(LivingEntity entity, ItemStack stack, ItemDisplayContext context, boolean leftHand,
			PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
		LowerModule.popHand();
	}
}
