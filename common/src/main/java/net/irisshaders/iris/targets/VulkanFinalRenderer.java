package net.irisshaders.iris.targets;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.irisshaders.iris.platform.IrisPlatformHelpers;
import net.irisshaders.iris.shaderpack.ShaderPack;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/** One external fullscreen program. Only the reload signal crosses threads. */
public final class VulkanFinalRenderer {
	private static final String PACK = System.getProperty("iris.vulkan.finalPack", "");
	private static final System.Logger LOG = System.getLogger("Iris");
	private static final AtomicBoolean RELOAD = new AtomicBoolean(true);
	private static VulkanFinalRenderer active;
	private static long revision;

	private final GpuFormat format;
	private final CompiledRenderPipeline present;
	private CompiledRenderPipeline program;
	private GpuTextureView result;

	public static boolean enabled() {
		return !PACK.isBlank();
	}

	public static void invalidate() {
		RELOAD.set(true);
	}

	public static void release() {
		if (active != null) {
			active.close();
			active = null;
			invalidate();
		}
	}

	public static void draw(GpuTextureView scene) {
		if (scene.getWidth(0) <= 0 || scene.getHeight(0) <= 0) return;
		boolean reload = RELOAD.getAndSet(false);
		if (active == null && !reload) return;
		try {
			if ((scene.texture().usage() & GpuTexture.USAGE_TEXTURE_BINDING) == 0) {
				throw new IllegalStateException("Scene color lacks USAGE_TEXTURE_BINDING");
			}
			GpuFormat format = scene.texture().getFormat();
			if (active == null || active.format != format) {
				var next = new VulkanFinalRenderer(scene, format);
				if (active != null) active.close();
				active = next;
			} else {
				active.resize(scene);
				if (reload) {
					try {
						var replacement = compile(format);
						var previous = active.program;
						active.program = replacement;
						previous.close();
					} catch (IOException | RuntimeException failure) {
						LOG.log(System.Logger.Level.ERROR, "Keeping previous final for " + PACK, failure);
					}
				}
			}
			active.render(scene);
		} catch (IOException | RuntimeException failure) {
			if (active != null) active.close();
			active = null;
			LOG.log(System.Logger.Level.ERROR, "Disabled " + PACK + " until F3+T", failure);
		}
	}

	private VulkanFinalRenderer(GpuTextureView scene, GpuFormat format) throws IOException {
		this.format = format;
		program = compile(format);
		try {
			resize(scene);
			present = FullscreenPipeline.present(format);
		} catch (RuntimeException | Error failure) {
			close();
			throw failure;
		}
	}

	private static CompiledRenderPipeline compile(GpuFormat format) throws IOException {
		var root = IrisPlatformHelpers.getInstance().getGameDir().resolve("shaderpacks").toRealPath();
		var directory = root.resolve(PACK).normalize();
		if (!root.equals(directory.getParent()) || !directory.getFileName().toString().equals(PACK)
				|| Files.isSymbolicLink(directory)) {
			throw new IOException("Expected a directory name in shaderpacks");
		}
		var source = ShaderPack.loadVulkanFinal(directory.resolve("shaders"));
		LOG.log(System.Logger.Level.INFO, "Compiling " + PACK + " final.vsh + final.fsh for " + format);
		return FullscreenPipeline.compile("final_" + ++revision, format, false, "colortex0",
			source.getVertexSource().orElseThrow(), source.getFragmentSource().orElseThrow());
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
	}

	private void render(GpuTextureView scene) {
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		var sampler = RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE,
			AddressMode.CLAMP_TO_EDGE, FilterMode.NEAREST, FilterMode.NEAREST, false);
		try (var pass = encoder.createRenderPass(() -> "Iris external final", result, Optional.empty())) {
			pass.setPipeline(program);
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
		if (result != null) {
			var texture = result.texture();
			result.close();
			texture.close();
		}
	}

	private void close() {
		closeResult();
		if (present != null) present.close();
		program.close();
	}
}
