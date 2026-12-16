package net.irisshaders.iris.mixin;

import net.irisshaders.iris.targets.WorldUniforms;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LevelRenderState.class)
public abstract class VKOnly_WorldState implements WorldUniforms.Holder {
	@Unique private final WorldUniforms iris$world = new WorldUniforms();

	@Override
	public WorldUniforms iris$worldUniforms() {
		return iris$world;
	}
}
