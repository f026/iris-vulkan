package net.irisshaders.iris.targets;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Immutable std140 pairs. Select an aligned slice without rewriting in-flight data. */
final class HandLights implements AutoCloseable {
	private enum Light {
		OFF(0, 0, 0, 0),
		TORCH(1.6f, 0.83f, 0.32f, 10),
		LANTERN(1.9f, 1.16f, 0.57f, 12),
		COPPER(0.18f, 1.48f, 0.39f, 10),
		REDSTONE(0.88f, 0.042f, 0.025f, 6),
		SOUL(0.29f, 1.08f, 1.75f, 9);

		private final float r, g, b, inverseRadiusSquared;

		Light(float r, float g, float b, float radius) {
			this.r = r;
			this.g = g;
			this.b = b;
			this.inverseRadiusSquared = radius == 0 ? 0 : 1 / (radius * radius);
		}

		void write(ByteBuffer data) {
			data.putFloat(r).putFloat(g).putFloat(b).putFloat(inverseRadiusSquared);
		}

		static Light of(ItemStack stack) {
			if (stack == null || stack.isEmpty()) return OFF;
			var item = stack.getItem();
			if (item == Items.TORCH) return TORCH;
			if (item == Items.COPPER_TORCH) return COPPER;
			if (item == Items.REDSTONE_TORCH) return REDSTONE;
			if (item == Items.LANTERN) return LANTERN;
			if (item == Items.SOUL_TORCH || item == Items.SOUL_LANTERN) return SOUL;
			return OFF;
		}
	}

	static boolean emits(ItemStack stack) {
		return Light.of(stack) != Light.OFF;
	}

	// Optional IrisWorld tail. Old packs keep the original 144-byte block.
	static final int AVATAR_BYTES = 4 * 16;

	static void writeAvatar(ByteBuffer data) {
		var state = Minecraft.getInstance().gameRenderer.gameRenderState();
		var level = state.levelRenderState;
		var camera = level.cameraRenderState;
		var player = level.playerRenderState;
		var avatar = player.avatarRenderState;
		if (state.optionsRenderState.cameraType.isFirstPerson() || !player.hasPlayer || avatar == null
				|| avatar.isSpectator || camera.isPanoramicMode || camera.entityRenderState.isSleeping) {
			clearAvatar(data);
			return;
		}
		// Already sorted by physical arm, including left-handed players.
		var left = Light.of(avatar.leftHandItemStack);
		var right = Light.of(avatar.rightHandItemStack);
		if (left == Light.OFF && right == Light.OFF) {
			clearAvatar(data);
			return;
		}
		// Yaw zero looks towards +Z. Subtract the camera before narrowing to floats.
		double yaw = Math.toRadians(avatar.bodyRot);
		float sin = (float) Math.sin(yaw), cos = (float) Math.cos(yaw);
		float side = 0.38f * avatar.scale;
		float x = (float) (avatar.x - camera.pos.x) - sin * side;
		float y = (float) (avatar.y - camera.pos.y) + 0.62f * avatar.boundingBoxHeight;
		float z = (float) (avatar.z - camera.pos.z) + cos * side;
		// Avoid temporary vectors on the render thread.
		position(data, camera.viewRotationMatrix, x + cos * side, y, z + sin * side, 1);
		position(data, camera.viewRotationMatrix, x - cos * side, y, z - sin * side, 1);
		left.write(data);
		right.write(data);
	}

	private static void clearAvatar(ByteBuffer data) {
		for (int i = 0; i < AVATAR_BYTES; i += Long.BYTES) data.putLong(0);
	}

	static void position(ByteBuffer data, org.joml.Matrix4fc m, float x, float y, float z, float w) {
		data.putFloat(m.m00() * x + m.m10() * y + m.m20() * z);
		data.putFloat(m.m01() * x + m.m11() * y + m.m21() * z);
		data.putFloat(m.m02() * x + m.m12() * y + m.m22() * z);
		data.putFloat(w);
	}

	private static final int SIZE = 32;
	private static final Light[] LIGHTS = Light.values();
	private final GpuBuffer buffer;
	private final GpuBufferSlice[] pairs = new GpuBufferSlice[LIGHTS.length * LIGHTS.length];

	HandLights() {
		var device = RenderSystem.getDevice();
		int alignment = Math.max(1, device.getDeviceInfo().limits().minUniformOffsetAlignment());
		int stride = (SIZE + alignment - 1) / alignment * alignment;
		var data = ByteBuffer.allocateDirect(stride * pairs.length).order(ByteOrder.nativeOrder());
		for (Light left : LIGHTS) {
			for (Light right : LIGHTS) {
				data.position(index(left, right) * stride);
				left.write(data);
				right.write(data);
			}
		}
		buffer = device.createBuffer(() -> "Iris hand lights", GpuBuffer.USAGE_UNIFORM, data.rewind());
		try {
			for (int i = 0; i < pairs.length; i++) pairs[i] = buffer.slice(i * stride, SIZE);
		} catch (RuntimeException | Error failure) {
			buffer.close();
			throw failure;
		}
	}

	private static int index(Light left, Light right) {
		return left.ordinal() * LIGHTS.length + right.ordinal();
	}

	GpuBufferSlice unlit() {
		return pairs[index(Light.OFF, Light.OFF)];
	}

	GpuBufferSlice current() {
		var state = Minecraft.getInstance().gameRenderer.gameRenderState();
		var level = state.levelRenderState;
		var camera = level.cameraRenderState;
		var player = level.playerRenderState;
		var avatar = player.avatarRenderState;
		if (!player.hasPlayer || avatar == null || avatar.isSpectator || !state.optionsRenderState.cameraType.isFirstPerson()
				|| camera.isPanoramicMode || camera.entityRenderState.isSleeping) return null;
		var hands = player.firstPersonHandsAndItems;
		var main = Light.of(hands.mainHandItem);
		var off = Light.of(hands.offHandItem);
		if (main == Light.OFF && off == Light.OFF) return null;
		return pairs[avatar.mainArm == HumanoidArm.LEFT ? index(main, off) : index(off, main)];
	}

	@Override
	public void close() {
		buffer.close();
	}
}
