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
