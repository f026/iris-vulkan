package net.irisshaders.iris.targets;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.irisshaders.iris.platform.IrisPlatformHelpers;
import net.irisshaders.iris.shaderpack.FinalPackContract;
import net.irisshaders.iris.shaderpack.FinalPackFiles;
import net.irisshaders.iris.shaderpack.ShaderPack;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/** One external fullscreen program. GPU state belongs to the render thread. */
public final class VulkanFinalRenderer {
	private static final boolean TEST = Boolean.getBoolean("iris.vulkan.renderTargetTest");
	private static final System.Logger LOG = System.getLogger("Iris");
	private static final AtomicBoolean RELOAD = new AtomicBoolean(true);
	private static volatile String selected = initialSelection();
	private static volatile String status = "off";
	private static VulkanFinalRenderer active;
	private static long revision;

	private final GpuFormat format;
	private final CompiledRenderPipeline present;
	private record Program(String name, CompiledRenderPipeline pipeline, boolean frame) {}
	private Program program;
	private GpuBuffer frame;
	private GpuTextureView result;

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
			LOG.log(System.Logger.Level.WARNING, "Cannot read Vulkan pack selection", failure);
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

	public static void draw(GpuTextureView scene) {
		if (scene.getWidth(0) <= 0 || scene.getHeight(0) <= 0) return;
		boolean reload = RELOAD.getAndSet(false);
		String name = selected;
		if (name.isBlank() || (active == null && !reload)) return;
		try {
			if ((scene.texture().usage() & GpuTexture.USAGE_TEXTURE_BINDING) == 0) {
				throw new IllegalStateException("Scene color lacks USAGE_TEXTURE_BINDING");
			}
			GpuFormat format = scene.texture().getFormat();
			if (active == null || active.format != format) {
				var next = new VulkanFinalRenderer(scene, format, name);
				if (active != null) active.close();
				active = next;
				status = name;
			} else {
				active.resize(scene);
				if (reload) {
					try {
						var replacement = compile(format, name);
						try {
							active.updateFrame(replacement.frame());
						} catch (RuntimeException | Error failure) {
							replacement.pipeline().close();
							throw failure;
						}
						var previous = active.program;
						active.program = replacement;
						status = name;
						previous.pipeline().close();
					} catch (IOException | RuntimeException failure) {
						status = active.program.name() + " (failed: " + name + ")";
						LOG.log(System.Logger.Level.ERROR, "Keeping previous final for " + name, failure);
					}
				}
			}
			active.render(scene);
		} catch (IOException | RuntimeException failure) {
			if (active != null) active.close();
			active = null;
			status = "off (failed: " + name + ")";
			LOG.log(System.Logger.Level.ERROR, "Disabled " + name + " until F3+T", failure);
		}
	}

	private VulkanFinalRenderer(GpuTextureView scene, GpuFormat format, String name) throws IOException {
		this.format = format;
		program = compile(format, name);
		try {
			resize(scene);
			present = FullscreenPipeline.present(format);
		} catch (RuntimeException | Error failure) {
			close();
			throw failure;
		}
	}

	private static Program compile(GpuFormat format, String name) throws IOException {
		var source = FinalPackFiles.read(packs(), name, ShaderPack::loadVulkanFinal);
		String fragment = source.getFragmentSource().orElseThrow();
		boolean frame = FinalPackContract.hasFrame(fragment);
		LOG.log(System.Logger.Level.INFO, "Compiling " + name + " final.vsh + final.fsh for " + format);
		var pipeline = FullscreenPipeline.compile("final_" + ++revision, format, false, "colortex0",
			source.getVertexSource().orElseThrow(), fragment, frame);
		return new Program(name, pipeline, frame);
	}

	private void updateFrame(boolean required) {
		if (required && frame == null) {
			float width = result.getWidth(0);
			float height = result.getHeight(0);
			var data = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
			data.putFloat(width).putFloat(height).putFloat(1f / width).putFloat(1f / height).flip();
			frame = RenderSystem.getDevice().createBuffer(() -> "IrisFrame", GpuBuffer.USAGE_UNIFORM, data);
		} else if (!required && frame != null) {
			frame.close();
			frame = null;
		}
	}

	private void resize(GpuTextureView scene) {
		int width = scene.getWidth(0);
		int height = scene.getHeight(0);
		if (result != null && result.getWidth(0) == width && result.getHeight(0) == height) return;
		var device = RenderSystem.getDevice();
		var texture = device.createTexture("Iris final output",
			GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING, format, width, height, 1, 1);
		GpuTextureView next;
		try {
			next = device.createTextureView(texture, 0, 1);
		} catch (RuntimeException | Error failure) {
			texture.close();
			throw failure;
		}
		closeResult();
		result = next;
		updateFrame(program.frame());
	}

	private void render(GpuTextureView scene) {
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		var sampler = RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE,
			AddressMode.CLAMP_TO_EDGE, FilterMode.NEAREST, FilterMode.NEAREST, false);
		try (var pass = encoder.createRenderPass(() -> "Iris external final", result, Optional.empty())) {
			pass.setPipeline(program.pipeline());
			if (frame != null) pass.setUniform("IrisFrame", frame.slice());
			pass.setUniform("colortex0", scene, sampler);
			pass.draw(3, 1, 0, 0);
		}
		try (var pass = encoder.createRenderPass(() -> "Iris final present", scene, Optional.empty())) {
			pass.setPipeline(present);
			pass.setUniform("InputColor", result, sampler);
			pass.draw(3, 1, 0, 0);
		}
	}

	private void closeResult() {
		updateFrame(false);
		if (result != null) {
			var texture = result.texture();
			result.close();
			texture.close();
		}
	}

	private void close() {
		closeResult();
		if (present != null) present.close();
		program.pipeline().close();
	}
}
