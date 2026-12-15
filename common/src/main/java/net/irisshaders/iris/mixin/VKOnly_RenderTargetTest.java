package net.irisshaders.iris.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import net.irisshaders.iris.targets.RenderTargetTestRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class VKOnly_RenderTargetTest {
	@Inject(method = "render", at = @At("TAIL"))
	private void iris$testTargets(CallbackInfo ci) {
		var client = Minecraft.getInstance();
		if (client.level == null) {
			RenderTargetTestRenderer.release();
			return;
		}
		if (client.gui.screen() == null
				&& ((GpuDeviceAccessor) RenderSystem.getDevice()).getBackend() instanceof VulkanDevice) {
			RenderTargetTestRenderer.draw(client.gameRenderer.mainRenderTarget().getColorTextureView());
		}
	}
}

@Mixin(LevelExtractor.class)
class VKOnly_RenderTargetReload {
	@Inject(method = "onResourceManagerReload", at = @At("HEAD"))
	private void iris$invalidateTargets(CallbackInfo ci) {
		RenderTargetTestRenderer.invalidate();
	}
}

@Mixin(Minecraft.class)
class VKOnly_RenderTargetShutdown {
	@Inject(method = "close", at = @At("HEAD"))
	private void iris$releaseTargets(CallbackInfo ci) {
		RenderTargetTestRenderer.release();
	}
}
