package net.irisshaders.iris.mixin;

import net.irisshaders.iris.targets.WorldUniforms;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelExtractor.class)
public abstract class VKOnly_WorldExtraction {
	@Shadow private ClientLevel level;
	@Shadow @Final private LevelRenderState levelRenderState;

	@Inject(method = "extract", at = @At("TAIL"), require = 1)
	private void iris$captureWorld(DeltaTracker tracker, Camera camera, float partialTick, CallbackInfo ci) {
		((WorldUniforms.Holder) levelRenderState).iris$worldUniforms().capture(
			level.getDefaultClockTime(), level.getRainLevel(partialTick), level.getThunderLevel(partialTick));
	}
}
