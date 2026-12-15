package net.irisshaders.iris.targets;

import com.google.common.collect.ImmutableSet;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.irisshaders.iris.gl.texture.DepthBufferFormat;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.shaderpack.properties.ShaderProperties;
import org.joml.Vector4f;
import org.joml.Vector4fc;

import java.util.Optional;
import java.util.OptionalDouble;

/** Opt-in, render-thread-only diagnostic. No shader pack or GL pipeline is initialized. */
public final class RenderTargetTestRenderer {
	private static final int[] OUTPUT = {0};
	private static final Optional<Vector4fc> BLACK = Optional.of(new Vector4f(0, 0, 0, 1));
	private static volatile boolean reload;
	private static boolean failed;
	private static RenderTargetTestRenderer active;

	private final PackDirectives directives = new PackDirectives(ImmutableSet.of(0), ShaderProperties.empty());
	private final BufferFlipper flipper = new BufferFlipper();
	private final GpuFormat screenFormat;
	private CompiledRenderPipeline pattern, invert, present;
	private GpuTexture depth;
	private RenderTargets targets;
	private final GpuFramebuffer[] writePattern = new GpuFramebuffer[2];
	private final GpuFramebuffer[] writeResult = new GpuFramebuffer[2];

	public static void invalidate() {
		reload = true;
	}

	public static void release() {
		if (active != null) {
			active.dispose();
			active = null;
		}
	}

	public static void draw(GpuTextureView screen) {
		if (failed && !reload) return;
		try {
			drawFrame(screen);
		} catch (RuntimeException failure) {
			failed = true;
			release();
			System.getLogger("Iris").log(System.Logger.Level.ERROR,
				"Vulkan target diagnostic disabled until resource reload", failure);
		}
	}

	private static void drawFrame(GpuTextureView screen) {
		int width = screen.getWidth(0);
		int height = screen.getHeight(0);
		if (width <= 0 || height <= 0) return;
		GpuFormat format = screen.texture().getFormat();
		if (reload || active == null || active.screenFormat != format) {
			reload = false;
			failed = false;
			var next = new RenderTargetTestRenderer(width, height, format);
			release();
			active = next;
		} else if (active.targets.getCurrentWidth() != width || active.targets.getCurrentHeight() != height) {
			active.resize(width, height);
		}
		active.render(screen);
	}

	private RenderTargetTestRenderer(int width, int height, GpuFormat format) {
		screenFormat = format;
		try {
			pattern = FullscreenPipeline.compile("pattern", GpuFormat.RGBA8_UNORM, true, """
				void main() {
				    vec3 c = uv.y < 0.5
				        ? (uv.x < 0.5 ? vec3(1,0,0) : vec3(0,1,0))
				        : (uv.x < 0.5 ? vec3(0,0,1) : vec3(1,1,0));
				    if (uv.x < 0.08 && uv.y < 0.12) c = vec3(0);
				    color = vec4(c, 1);
				}
				""");
			invert = FullscreenPipeline.compile("invert", GpuFormat.RGBA8_UNORM, false, """
				void main() { color = vec4(1.0 - texelFetch(InputColor, ivec2(gl_FragCoord.xy), 0).rgb, 1); }
				""");
			present = FullscreenPipeline.present(format);
			resize(width, height);
		} catch (RuntimeException | Error failure) {
			dispose();
			throw failure;
		}
	}

	private void resize(int width, int height) {
		GpuTexture next = RenderSystem.getDevice().createTexture("Iris test depth",
			GpuTexture.USAGE_RENDER_ATTACHMENT, GpuFormat.D32_FLOAT, width, height, 1, 1);
		try {
			if (targets == null) {
				targets = new RenderTargets(width, height, next, 0, DepthBufferFormat.DEPTH32F,
					directives.getRenderTargetDirectives().getRenderTargetSettings(), directives);
			} else {
				targets.resizeIfNeeded(0, next, width, height, DepthBufferFormat.DEPTH32F, directives);
			}
		} catch (RuntimeException | Error failure) {
			next.close();
			throw failure;
		}
		if (depth != null) depth.close();
		depth = next;
		for (int side = 0; side < 2; side++) {
			ImmutableSet<Integer> readsAlt = side == 1 ? ImmutableSet.of(0) : ImmutableSet.of();
			ImmutableSet<Integer> seedMain = side == 0 ? ImmutableSet.of(0) : ImmutableSet.of();
			writePattern[side] = targets.createGpuFramebuffer(seedMain, OUTPUT, true);
			writeResult[side] = targets.createGpuFramebuffer(readsAlt, OUTPUT, false);
		}
	}

	private void render(GpuTextureView screen) {
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		boolean alt = flipper.isFlipped(0);
		int side = alt ? 1 : 0;
		try (var pass = writePattern[side].begin(encoder, () -> "Iris pattern", BLACK, OptionalDouble.of(0))) {
			pass.setPipeline(pattern);
			pass.draw(3, 1, 0, 0);
		}
		try (var pass = writeResult[side].begin(encoder, () -> "Iris invert", BLACK, OptionalDouble.empty())) {
			sample(pass, invert, alt);
		}
		targets.onFullClear();
		flipper.flip(0);
		try (var pass = encoder.createRenderPass(() -> "Iris present", screen, Optional.empty())) {
			sample(pass, present, !alt);
		}
	}

	private void sample(RenderPass pass, CompiledRenderPipeline pipeline, boolean alt) {
		RenderTarget target = targets.get(0);
		pass.setPipeline(pipeline);
		pass.setUniform("InputColor", target.getGpuTextureView(alt), target.getGpuSampler(alt));
		pass.draw(3, 1, 0, 0);
	}

	private void dispose() {
		if (targets != null) targets.destroy();
		if (depth != null) depth.close();
		if (present != null) present.close();
		if (invert != null) invert.close();
		if (pattern != null) pattern.close();
	}
}
