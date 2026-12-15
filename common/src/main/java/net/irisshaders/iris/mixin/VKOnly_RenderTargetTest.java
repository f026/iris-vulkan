package net.irisshaders.iris.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import net.irisshaders.iris.targets.RenderTargetTestRenderer;
import net.irisshaders.iris.targets.VulkanFinalRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class VKOnly_RenderTargetTest {
	// render3dHud may clear the main depth texture for the hand.
	@Inject(method = "renderLevel", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/GameRenderer;render3dHud(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/OptionsRenderState;Z)V"), require = 1)
	private void iris$beforeHud(CallbackInfo ci) {
		if (VulkanFinalRenderer.enabled()
				&& ((GpuDeviceAccessor) RenderSystem.getDevice()).getBackend() instanceof VulkanDevice) {
			var target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
			VulkanFinalRenderer.beforeHud(target.getColorTextureView(), target.getDepthTextureView());
		}
	}

	@Inject(method = "renderLevel", at = @At("TAIL"))
	private void iris$finalPass(CallbackInfo ci) {
		if (VulkanFinalRenderer.enabled()
				&& ((GpuDeviceAccessor) RenderSystem.getDevice()).getBackend() instanceof VulkanDevice) {
			VulkanFinalRenderer.afterHud(Minecraft.getInstance().gameRenderer.mainRenderTarget().getColorTextureView());
		}
	}

	@Inject(method = "render", at = @At("TAIL"))
	private void iris$testTargets(CallbackInfo ci) {
		var client = Minecraft.getInstance();
		if (client.level == null) {
			VulkanFinalRenderer.release();
			RenderTargetTestRenderer.release();
			return;
		}
		if (!VulkanFinalRenderer.enabled()) VulkanFinalRenderer.release();
		if (VulkanFinalRenderer.diagnostic() && client.gui.screen() == null
				&& ((GpuDeviceAccessor) RenderSystem.getDevice()).getBackend() instanceof VulkanDevice) {
			RenderTargetTestRenderer.draw(client.gameRenderer.mainRenderTarget().getColorTextureView());
		}
	}
}

@Mixin(LevelExtractor.class)
class VKOnly_RenderTargetReload {
	@Inject(method = "onResourceManagerReload", at = @At("HEAD"))
	private void iris$invalidateTargets(CallbackInfo ci) {
		VulkanFinalRenderer.invalidate();
		RenderTargetTestRenderer.invalidate();
	}
}

@Mixin(Minecraft.class)
class VKOnly_RenderTargetShutdown {
	@Inject(method = "close", at = @At("HEAD"))
	private void iris$releaseTargets(CallbackInfo ci) {
		VulkanFinalRenderer.release();
		RenderTargetTestRenderer.release();
	}
}
