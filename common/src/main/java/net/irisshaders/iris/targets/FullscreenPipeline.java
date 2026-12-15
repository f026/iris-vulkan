package net.irisshaders.iris.targets;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.UniformType;
import net.minecraft.resources.Identifier;
import java.util.Objects;
import java.util.Optional;

final class FullscreenPipeline {
	private static final String VERTEX = """
			#version 460 core
			layout(location=0) out vec2 uv;
			void main() {
			    uv = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
			    gl_Position = vec4(2.0 * uv - 1.0, 0.5, 1.0);
			}
			""";

	static CompiledRenderPipeline present(GpuFormat format) {
		return compile("present", format, false, """
				void main() { color = texelFetch(InputColor, ivec2(gl_FragCoord.xy), 0); }
				""");
	}

	static CompiledRenderPipeline compile(String name, GpuFormat format, boolean depth, String body) {
		String fragment = """
			#version 460 core
			layout(location=0) in vec2 uv;
			layout(location=0) out vec4 color;
			""" + (depth ? "" : "layout(set=0,binding=0) uniform sampler2D InputColor;\n") + body;
		return compile(name, format, depth, "InputColor", VERTEX, fragment, false, false, false, false);
	}

	static CompiledRenderPipeline compile(String name, GpuFormat format, boolean depth, String sampler,
										  String vertex, String fragment, boolean frame, boolean aux, boolean readsDepth, boolean handLights) {
		var id = Identifier.fromNamespaceAndPath("iris", "target_test/" + name);
		var builder = RenderPipeline.builder().withLocation(id).withVertexShader(id).withFragmentShader(id)
			.withColorTargetState(new ColorTargetState(Optional.empty(), format, ColorTargetState.WRITE_ALL))
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false);
		if (depth) {
			builder.withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, true));
		} else {
			var layout = BindGroupLayout.builder()
				.withUniform(sampler, UniformType.COMBINED_IMAGE_SAMPLER);
			if (readsDepth) layout.withUniform("depthtex0", UniformType.COMBINED_IMAGE_SAMPLER);
			if (handLights) {
				layout.withUniform("IrisHandLight", UniformType.UNIFORM_BUFFER);
				layout.withUniform("Projection", UniformType.UNIFORM_BUFFER);
			}
			if (frame) layout.withUniform("IrisFrame", UniformType.UNIFORM_BUFFER);
			if (aux) layout.withUniform("colortex1", UniformType.COMBINED_IMAGE_SAMPLER);
			builder.withBindGroupLayout(layout.build());
		}
		var source = new ShaderSource() {
			@Override
			public String getShader(Identifier shader, ShaderType type) {
				if (!id.equals(shader)) return null;
				if (type == ShaderType.FRAGMENT) return fragment;
				if (type != ShaderType.VERTEX) return null;
				return vertex;
			}

			@Override public CachedIncludeSource getInclude(Identifier shader) { return null; }
			@Override public void close() {}
		};
		try {
			return Objects.requireNonNull(RenderSystem.getDevice().compilePipeline(builder.build(), source, Runnable::run)
				.join().finishCompile(), "Failed to compile " + id);
		} finally {
			source.close();
		}
	}
}
