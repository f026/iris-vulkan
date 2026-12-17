package net.irisshaders.iris.targets;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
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

	public static GpuBufferSlice upload(CommandEncoder encoder, boolean avatarLights, boolean fireLights) {
		var level = Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState;
		var snapshot = ((Holder) level).iris$worldUniforms();
		int alignment = Math.max(16, RenderSystem.getDevice().getDeviceInfo().limits().minUniformOffsetAlignment());
		int bytes = SIZE + (avatarLights ? HandLights.AVATAR_BYTES : 0) + (fireLights ? 3 * 16 : 0);
		try (var mapped = encoder.transientMemory().allocateGpuMapped(bytes, alignment, GpuBuffer.USAGE_UNIFORM)) {
			var data = mapped.data().order(ByteOrder.nativeOrder());
			snapshot.write(data, level);
			if (avatarLights) HandLights.writeAvatar(data);
			if (fireLights) writeFire(data, level);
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

	// Extracted states only. Slot zero is local, the other two are the closest visible burning mobs.
	static void writeFire(ByteBuffer data, LevelRenderState level) {
		var player = level.playerRenderState;
		var avatar = player.avatarRenderState;
		var camera = level.cameraRenderState;
		boolean first = Minecraft.getInstance().gameRenderer.gameRenderState().optionsRenderState.cameraType.isFirstPerson();
		boolean burning = player.hasPlayer && avatar != null && !avatar.isSpectator
			&& (first ? player.isOnFire : avatar.displayFireAnimation);
		// irisWeather.w is reserved for the fire profile. Animate once per frame, even with frozen daylight.
		float age = avatar == null ? 0 : avatar.ageInTicks;
		data.putFloat(SIZE - Float.BYTES, flicker(age));
		source(data, level, burning ? avatar : null, 1);
		EntityRenderState near = null, next = null;
		double a = 256, b = 256;
		var entities = level.entityRenderStates;
		for (int i = 0; i < entities.size(); i++) {
			var e = entities.get(i);
			if (!e.displayFireAnimation || !(e instanceof LivingEntityRenderState)
					|| e instanceof AvatarRenderState || e.isInvisible) continue;
			double dx = e.x - camera.pos.x, dy = e.y + e.boundingBoxHeight * 0.5 - camera.pos.y;
			double dz = e.z - camera.pos.z;
			double d = dx * dx + dy * dy + dz * dz;
			if (d < a) {
				next = near;
				b = a;
				near = e;
				a = d;
			} else if (d < b) {
				next = e;
				b = d;
			}
		}
		// Fade over the last four blocks to avoid a hard cutoff.
		source(data, level, near, (float) Math.min(1, (256 - a) / 112));
		source(data, level, next, (float) Math.min(1, (256 - b) / 112));
	}

	private static float flicker(float t) {
		return (float) (1 + 0.048 * Math.sin(t * 0.83) + 0.032 * Math.sin(t * 1.71));
	}

	private static void source(ByteBuffer data, LevelRenderState level, EntityRenderState e, float strength) {
		if (e == null) {
			data.putLong(0).putLong(0);
			return;
		}
		var cam = level.cameraRenderState;
		HandLights.position(data, cam.viewRotationMatrix, (float) (e.x - cam.pos.x),
			(float) (e.y - cam.pos.y) + 0.5f * e.boundingBoxHeight, (float) (e.z - cam.pos.z),
			strength * flicker(e.ageInTicks));
	}

	private static void direction(ByteBuffer data, float angle, boolean visible) {
		// SkyRenderer rotates +Y around X, then around Y by -90 degrees.
		if (visible) data.putFloat((float) -Math.sin(angle)).putFloat((float) Math.cos(angle)).putFloat(0).putFloat(1);
		else data.putLong(0).putLong(0);
	}
}
