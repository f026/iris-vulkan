package net.irisshaders.iris.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.irisshaders.iris.targets.VulkanFinalRenderer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class VKOnly_HandLight {
	// World lighting runs before the first-person model is submitted.
	@ModifyArg(method = "submitArmWithItem", index = 2, require = 2,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private int iris$heldItemLight(int original, @Local(argsOnly = true) ItemStack stack) {
		return VulkanFinalRenderer.emitsHandLight(stack) ? LightCoordsUtil.FULL_BRIGHT : original;
	}
}
