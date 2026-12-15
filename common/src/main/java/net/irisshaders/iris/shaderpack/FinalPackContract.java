package net.irisshaders.iris.shaderpack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.regex.Pattern;

/** Admission checks for the narrow Vulkan profile. RenderPearl validates the GLSL itself. */
public final class FinalPackContract {
	private static final Pattern COMMENTS = Pattern.compile("(?s)/\\*.*?\\*/|//[^\\r\\n]*");
	private static final Pattern SAMPLER = Pattern.compile(
		"layout\\s*\\(\\s*set\\s*=\\s*0\\s*,\\s*binding\\s*=\\s*0\\s*\\)\\s*uniform\\s+sampler2D\\s+colortex0\\s*;");
	private static final Pattern AUX = Pattern.compile(
		"layout\\s*\\(\\s*set\\s*=\\s*0\\s*,\\s*binding\\s*=\\s*2\\s*\\)\\s*uniform\\s+sampler2D\\s+colortex1\\s*;");
	private static final Pattern DEPTH = Pattern.compile(
		"layout\\s*\\(\\s*set\\s*=\\s*0\\s*,\\s*binding\\s*=\\s*1\\s*\\)\\s*uniform\\s+sampler2D\\s+depthtex0\\s*;");
	private static final Pattern LIGHTS = Pattern.compile(
		"layout\\s*\\(\\s*std140\\s*,\\s*set\\s*=\\s*0\\s*,\\s*binding\\s*=\\s*2\\s*\\)\\s*uniform\\s+IrisHandLight\\s*\\{"
			+ "\\s*vec4\\s+leftLight\\s*;\\s*vec4\\s+rightLight\\s*;\\s*\\}\\s*;");
	private static final Pattern PROJECTION = Pattern.compile(
		"layout\\s*\\(\\s*std140\\s*,\\s*set\\s*=\\s*0\\s*,\\s*binding\\s*=\\s*3\\s*\\)\\s*uniform\\s+Projection\\s*\\{\\s*mat4\\s+ProjMat\\s*;\\s*\\}\\s*;");
	private static final Pattern FRAME = Pattern.compile(
		"layout\\s*\\(\\s*std140\\s*,\\s*set\\s*=\\s*0\\s*,\\s*binding\\s*=\\s*1\\s*\\)\\s*uniform\\s+IrisFrame\\s*\\{\\s*vec4\\s+irisView\\s*;\\s*\\}\\s*;");
	private static final Pattern OTHER_RESOURCE = Pattern.compile("\\b(uniform|buffer|shared|image\\w+|sampler\\w+|subpassInput|gl_FragDepth)\\b");
	private static final Pattern COLOR = Pattern.compile("layout\\s*\\(\\s*location\\s*=\\s*0\\s*\\)\\s*out\\s+vec4\\s+\\w+\\s*;");

	private static final Set<String> STAGES = Set.of("composite.vsh", "composite.fsh",
		"composite1.vsh", "composite1.fsh", "final.vsh", "final.fsh");

	static boolean isStage(String path) {
		return STAGES.contains(path);
	}

	/** The only supported size override describes the auxiliary output of composite. */
	static boolean checkDirectory(Path root) throws IOException {
		try (var paths = Files.walk(root)) {
			for (var path : paths.toList()) {
				var relative = root.relativize(path).toString();
				if (Files.isSymbolicLink(path)) throw new IOException("Symbolic link in shader sources: " + relative);
				if (Files.isDirectory(path)) continue;
				if (!Files.isRegularFile(path) || !(isStage(relative) || relative.equals("shaders.properties")
						|| relative.endsWith(".glsl"))) {
					throw new IOException("Unsupported file in Vulkan post-processing pack: " + relative);
				}
			}
		}
		boolean aux = Files.exists(root.resolve("shaders.properties"));
		if (aux && !Files.readString(root.resolve("shaders.properties")).strip().equals("size.buffer.colortex1=0.5 0.5")) {
			throw new IOException("Only size.buffer.colortex1=0.5 0.5 is supported in shaders.properties");
		}
		boolean second = aux || Files.exists(root.resolve("composite1.vsh")) || Files.exists(root.resolve("composite1.fsh"));
		for (String name : new String[]{"composite", "composite1", "final"}) {
			boolean v = Files.isRegularFile(root.resolve(name + ".vsh"));
			boolean f = Files.isRegularFile(root.resolve(name + ".fsh"));
			if (v != f || (!v && (second || name.equals("final")))) {
				throw new IOException("Missing " + name + (v ? ".fsh" : ".vsh"));
			}
		}
		return aux;
	}

	static String withoutComments(String source) {
		return COMMENTS.matcher(source).replaceAll(" ");
	}

	static boolean hasHandLights(String fragment) {
		return LIGHTS.matcher(withoutComments(fragment)).find();
	}

	public static boolean hasFrame(String fragment) {
		return FRAME.matcher(withoutComments(fragment)).find();
	}

	static void checkSources(String vertex, String fragment) throws IOException {
		checkSources(vertex, fragment, false);
	}

	static boolean checkSources(String vertex, String fragment, boolean aux) throws IOException {
		String vs = withoutComments(vertex);
		String fs = withoutComments(fragment);
		boolean lights = LIGHTS.matcher(fs).find();
		if (lights) {
			if (!DEPTH.matcher(fs).find() || !PROJECTION.matcher(vs).find()) {
				throw new IOException("IrisHandLight requires depthtex0 and vertex Projection at binding 3");
			}
			vs = PROJECTION.matcher(vs).replaceFirst("");
			fs = LIGHTS.matcher(fs).replaceFirst("");
		}
		if (OTHER_RESOURCE.matcher(vs).find()) throw new IOException("Unsupported resource in vertex stage");
		var sampler = SAMPLER.matcher(fs);
		if (!sampler.find()) throw new IOException("Fragment stage requires colortex0 at set 0, binding 0");
		String remaining = sampler.replaceFirst("");
		if (aux) {
			if (!FRAME.matcher(remaining).find() || !AUX.matcher(remaining).find()) {
				throw new IOException("Expected IrisFrame and colortex1 at set 0, binding 2");
			}
			remaining = AUX.matcher(remaining).replaceFirst("");
		}
		// Native depth profile uses the second slot instead of IrisFrame.
		boolean depth = DEPTH.matcher(remaining).find();
		if (depth && (aux || FRAME.matcher(remaining).find())) {
			throw new IOException("depthtex0 cannot share binding 1 with IrisFrame");
		}
		remaining = (depth ? DEPTH : FRAME).matcher(remaining).replaceFirst("");
		if (OTHER_RESOURCE.matcher(remaining).find()) throw new IOException("Unsupported resource in fragment stage");
		var output = COLOR.matcher(remaining);
		if (!output.find() || Pattern.compile("\\bout\\b").matcher(output.replaceFirst("")).find()) {
			throw new IOException("Fragment stage requires one vec4 output at location 0");
		}
		return depth;
	}
}
