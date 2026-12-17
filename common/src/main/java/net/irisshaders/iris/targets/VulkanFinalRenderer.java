package net.irisshaders.iris.targets;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.irisshaders.iris.platform.IrisPlatformHelpers;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.shaderpack.FinalPackFiles;
import net.irisshaders.iris.shaderpack.FinalPackContract.Bindings;
import net.irisshaders.iris.shaderpack.FinalPackContract.Requirements;
import net.irisshaders.iris.shaderpack.ShaderPack;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/** One to three external fullscreen programs. GPU state belongs to the render thread. */
public final class VulkanFinalRenderer {
	private static final boolean TEST = Boolean.getBoolean("iris.vulkan.renderTargetTest");
	private static final AtomicBoolean RELOAD = new AtomicBoolean(true);
	private static volatile String selected = initialSelection();
	private static volatile String status = "off";
	private static VulkanFinalRenderer active;
	private static long revision;

	private final GpuFormat format;
	private record Pass(Supplier<String> label, String sampler, CompiledRenderPipeline pipeline, Bindings bindings) {}
	private record Program(String name, Pass[] passes, Requirements needs, boolean avatarLights, boolean fireLights, boolean half, HandLights lights) {
		void close() {
			if (lights != null) lights.close();
			for (Pass pass : passes) if (pass != null) pass.pipeline().close();
		}
	}
	private Program program;
	private GpuBuffer frame;
	private GpuTextureView result;
	private GpuTextureView intermediate;

	public static Path packs() {
		return IrisPlatformHelpers.getInstance().getGameDir().resolve("shaderpacks");
	}

	private static Path config() {
		return IrisPlatformHelpers.getInstance().getConfigDir().resolve("iris-vulkan-pack.txt");
	}

	private static String initialSelection() {
		if (TEST) return "";
		String override = System.getProperty("iris.vulkan.finalPack", "");
		if (!override.isBlank()) return override;
		try {
			if (Files.exists(config())) return Files.readString(config());
		} catch (IOException failure) {
			Iris.logger.warn("Cannot read Vulkan pack selection", failure);
		}
		return "";
	}

	public static void select(String name) throws IOException {
		if (TEST) throw new IOException("Disable iris.vulkan.renderTargetTest first");
		Path file = config();
		Files.createDirectories(file.getParent());
		Path temp = Files.createTempFile(file.getParent(), "iris-vulkan-", ".tmp");
		try {
			Files.writeString(temp, name);
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} finally {
			Files.deleteIfExists(temp);
		}
		selected = name;
		invalidate();
	}

	public static String selected() {
		return selected;
	}

	public static String status() {
		if (TEST) return "M1 diagnostic";
		if (!enabled()) return "off";
		return RELOAD.get() ? "pending: " + selected : status;
	}

	public static boolean diagnostic() {
		return TEST;
	}

	public static boolean emitsHandLight(ItemStack stack) {
		return enabled() && active != null && active.program.lights() != null && HandLights.emits(stack);
	}

	public static boolean enabled() {
		return !selected.isBlank();
	}

	public static void invalidate() {
		RELOAD.set(true);
	}

	public static void release() {
		if (active == null && RELOAD.get()) return;
		status = "off";
		invalidate();
		if (active != null) {
			active.close();
			active = null;
		}
	}

	public static void beforeHud(GpuTextureView scene, GpuTextureView depth) {
		if (scene.getWidth(0) <= 0 || scene.getHeight(0) <= 0) return;
		boolean reload = RELOAD.get() && RELOAD.getAndSet(false);
		String name = selected;
		if (name.isBlank() || (active == null && !reload)) return;
		try {
			if ((scene.texture().usage() & GpuTexture.USAGE_TEXTURE_BINDING) == 0) {
				throw new IllegalStateException("Scene color lacks USAGE_TEXTURE_BINDING");
			}
			GpuFormat format = scene.texture().getFormat();
			if (active == null || active.format != format) {
				var next = new VulkanFinalRenderer(scene, depth, format, name);
				if (active != null) active.close();
				active = next;
				status = name;
			} else {
				if (reload) {
					try {
						active.replace(scene, depth, name);
						status = name;
					} catch (IOException | RuntimeException failure) {
						status = active.program.name() + " (failed: " + name + ")";
						Iris.logger.warn("[Iris Vulkan] Rejected " + name + ", keeping " + active.program.name()
							+ " until reload. Reason: " + failure, failure);
					}
				}
				active.resize(scene, active.program);
			}
			if (active.program.needs().depth()) {
				checkDepth(scene, depth);
				var lights = active.program.lights();
				var pair = lights == null ? null : lights.current();
				if (lights != null && pair == null) {
					if (active.program.needs().skipUnlit()) return;
					pair = lights.unlit();
				}
				active.render(scene, depth, pair);
			}
		} catch (IOException | RuntimeException failure) {
			disable(name, failure);
		}
	}

	public static void afterHud(GpuTextureView scene) {
		if (active == null || active.program.needs().depth()) return;
		try {
			active.render(scene, null, null);
		} catch (RuntimeException failure) {
			disable(active.program.name(), failure);
		}
	}

	private static void disable(String name, Exception failure) {
		if (active != null) active.close();
		active = null;
		status = "off (failed: " + name + ")";
		Iris.logger.error("[Iris Vulkan] Disabled " + name + " until F3+T: " + failure, failure);
	}

	private static void checkDepth(GpuTextureView scene, GpuTextureView depth) {
		if (depth == null || (depth.texture().usage() & GpuTexture.USAGE_TEXTURE_BINDING) == 0
				|| depth.getWidth(0) != scene.getWidth(0) || depth.getHeight(0) != scene.getHeight(0)) {
			throw new IllegalStateException("Missing, non-sampleable or mismatched scene depth");
		}
	}

	private VulkanFinalRenderer(GpuTextureView scene, GpuTextureView depth, GpuFormat format, String name) throws IOException {
		this.format = format;
		replace(scene, depth, name);
	}

	private static Supplier<String> label(String text) {
		return () -> text;
	}

	private void replace(GpuTextureView scene, GpuTextureView depth, String name) throws IOException {
		var sources = FinalPackFiles.read(packs(), name, ShaderPack::loadVulkanStages);
		int count = sources.size();
		var layouts = sources.stream().map(ShaderPack.VulkanStage::bindings).toList();
		var needs = Requirements.of(layouts);
		if (needs.depth()) checkDepth(scene, depth);
		var next = new Program(name, new Pass[Math.max(2, count)], needs,
			layouts.stream().anyMatch(Bindings::avatarLights), layouts.stream().anyMatch(Bindings::fireLights),
			count == 3 && sources.get(1).bindings().aux(), needs.lights() ? new HandLights() : null);
		String stage = "setup";
		try {
			for (int i = 0; i < count; i++) {
				var source = sources.get(i);
				stage = source.name();
				var pipeline = FullscreenPipeline.compile(stage + "_" + ++revision, format, false, "colortex0",
					source.vertex(), source.fragment(), source.bindings());
				next.passes()[i] = new Pass(label("Iris " + stage), "colortex0", pipeline, source.bindings());
			}
			if (count == 1) {
				stage = "present";
				next.passes()[1] = new Pass(() -> "Iris present", "InputColor", FullscreenPipeline.present(format), Bindings.COLOR_ONLY);
			}
			stage = "resize";
			resize(scene, next);
		} catch (RuntimeException failure) {
			next.close();
			throw new IOException(stage + ": " + failure, failure);
		} catch (Error failure) {
			next.close();
			throw failure;
		}
		var previous = program;
		program = next;
		if (previous != null) previous.close();
		Iris.logger.info("[Iris Vulkan] Activated " + name + " (" + count + " external passes, half=" + next.half() + ")");
	}

	private GpuTextureView allocate(int width, int height) {
		var device = RenderSystem.getDevice();
		var texture = device.createTexture("Iris post-process",
			GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING, format, width, height, 1, 1);
		try {
			return device.createTextureView(texture, 0, 1);
		} catch (RuntimeException | Error failure) {
			texture.close();
			throw failure;
		}
	}

	// Prepare every replacement before retiring resources used by the last valid chain.
	private void resize(GpuTextureView scene, Program next) {
		int w = scene.getWidth(0);
		int h = scene.getHeight(0);
		boolean resized = result == null || result.getWidth(0) != w || result.getHeight(0) != h;
		if (!resized && next == program) return;
		GpuTextureView full = resized ? null : result;
		GpuTextureView first = null;
		GpuBuffer uniform = next.needs().frame() && !resized ? frame : null;
		try {
			if (full == null) full = allocate(w, h);
			if (next.passes().length == 3) {
				int x = next.half() ? Math.max(1, w / 2) : w;
				int y = next.half() ? Math.max(1, h / 2) : h;
				first = intermediate != null && intermediate.getWidth(0) == x && intermediate.getHeight(0) == y
					? intermediate : allocate(x, y);
			}
			if (next.needs().frame() && uniform == null) {
				var data = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
				data.putFloat(w).putFloat(h).putFloat(1f / w).putFloat(1f / h).flip();
				uniform = RenderSystem.getDevice().createBuffer(() -> "IrisFrame", GpuBuffer.USAGE_UNIFORM, data);
			}
		} catch (RuntimeException | Error failure) {
			if (first != intermediate) releaseView(first);
			if (full != result) releaseView(full);
			throw failure;
		}
		if (result != full) releaseView(result);
		if (intermediate != first) releaseView(intermediate);
		if (frame != null && frame != uniform) frame.close();
		frame = uniform;
		result = full;
		intermediate = first;
	}

	private void render(GpuTextureView scene, GpuTextureView depth, GpuBufferSlice lights) {
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		var sampler = RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE,
			AddressMode.CLAMP_TO_EDGE, FilterMode.NEAREST, FilterMode.NEAREST, false);
		var linear = program.half() ? RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE,
			AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, false) : sampler;
		var passes = program.passes();
		var world = program.needs().world() ? WorldUniforms.upload(encoder, program.avatarLights(), program.fireLights()) : null;
		GpuTextureView input = scene;
		for (int i = 0; i < passes.length; i++) {
			var step = passes[i];
			var output = switch (passes.length - i) {
				case 3 -> intermediate;
				case 2 -> result;
				default -> scene;
			};
			try (var pass = encoder.createRenderPass(step.label(), output, Optional.empty())) {
				pass.setPipeline(step.pipeline());
				pass.setUniform(step.sampler(), step.bindings().aux() ? scene : input, output == intermediate ? linear : sampler);
				var inputs = step.bindings().inputs();
				for (int slot = 0; slot < inputs.size(); slot++) {
					var resource = inputs.get(slot);
					switch (resource) {
						case DEPTH_TEXTURE -> pass.setUniform(resource.uniform, depth, sampler);
						case WORLD_DATA -> pass.setUniform(resource.uniform, world);
						case HAND_DATA -> pass.setUniform(resource.uniform, lights);
						case CAMERA -> pass.setUniform(resource.uniform, RenderSystem.getProjectionMatrixBuffer());
						case FRAME_DATA -> pass.setUniform(resource.uniform, frame.slice());
						case AUX_TEXTURE -> pass.setUniform(resource.uniform, intermediate, linear);
					}
				}
				pass.draw(3, 1, 0, 0);
			}
			input = output;
		}
	}

	private static void releaseView(GpuTextureView view) {
		if (view == null) return;
		var texture = view.texture();
		view.close();
		texture.close();
	}

	private void close() {
		releaseView(intermediate);
		releaseView(result);
		if (frame != null) frame.close();
		program.close();
	}
}
