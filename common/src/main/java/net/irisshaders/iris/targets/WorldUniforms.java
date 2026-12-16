package net.irisshaders.iris.targets;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.level.dimension.DimensionType;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Extra values owned by one extracted level state, never shared across frames. */
public final class WorldUniforms {
	public interface Holder {
		WorldUniforms iris$worldUniforms();
	}

	private static final int SIZE = 144;
	private int ticks;
	private float rain, thunder;

	public void capture(long clock, float rain, float thunder) {
		this.ticks = Math.floorMod(clock, 24000);
		this.rain = rain;
		this.thunder = thunder;
	}

	public static GpuBufferSlice upload(CommandEncoder encoder) {
		var level = Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState;
		var snapshot = ((Holder) level).iris$worldUniforms();
		int alignment = Math.max(16, RenderSystem.getDevice().getDeviceInfo().limits().minUniformOffsetAlignment());
		try (var mapped = encoder.transientMemory().allocateGpuMapped(SIZE, alignment, GpuBuffer.USAGE_UNIFORM)) {
			snapshot.write(mapped.data().order(ByteOrder.nativeOrder()), level);
			return mapped.slice();
		}
	}

	void write(ByteBuffer data, LevelRenderState level) {
		var camera = level.cameraRenderState;
		var pos = camera.pos;
		var sky = level.skyRenderState;
		camera.viewRotationMatrix.get(data);
		data.position(data.position() + 64);
		// Split the translation so packs can reconstruct local coordinates far from spawn.
		float x = (float) pos.x, y = (float) pos.y, z = (float) pos.z;
		data.putFloat(x).putFloat(y).putFloat(z).putFloat(ticks);
		data.putFloat((float) (pos.x - x)).putFloat((float) (pos.y - y)).putFloat((float) (pos.z - z)).putFloat(level.worldPartialTicks);
		boolean celestial = sky.skybox == DimensionType.Skybox.OVERWORLD;
		direction(data, sky.sunAngle, celestial);
		direction(data, sky.moonAngle, celestial);
		data.putFloat(rain).putFloat(thunder).putFloat(camera.depthFar).putFloat(0);
	}

	private static void direction(ByteBuffer data, float angle, boolean visible) {
		// SkyRenderer rotates +Y around X, then around Y by -90 degrees.
		if (visible) data.putFloat((float) -Math.sin(angle)).putFloat((float) Math.cos(angle)).putFloat(0).putFloat(1);
		else data.putLong(0).putLong(0);
	}
}
