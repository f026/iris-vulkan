package net.irisshaders.iris.shaderpack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/** Admission checks for the narrow Vulkan profile. RenderPearl validates the GLSL itself. */
public final class FinalPackContract {
	private static final Pattern COMMENTS = Pattern.compile("(?s)/\\*.*?\\*/|//[^\\r\\n]*");
	private static final Pattern SAMPLER = Pattern.compile(
		"layout\\s*\\(\\s*set\\s*=\\s*0\\s*,\\s*binding\\s*=\\s*0\\s*\\)\\s*uniform\\s+sampler2D\\s+colortex0\\s*;");
	private static final Pattern FRAME = Pattern.compile(
		"layout\\s*\\(\\s*std140\\s*,\\s*set\\s*=\\s*0\\s*,\\s*binding\\s*=\\s*1\\s*\\)\\s*uniform\\s+IrisFrame\\s*\\{\\s*vec4\\s+irisView\\s*;\\s*\\}\\s*;");
	private static final Pattern OTHER_RESOURCE = Pattern.compile("\\b(uniform|buffer|shared|image\\w+|sampler\\w+|subpassInput|gl_FragDepth)\\b");
	private static final Pattern COLOR = Pattern.compile("layout\\s*\\(\\s*location\\s*=\\s*0\\s*\\)\\s*out\\s+vec4\\s+\\w+\\s*;");

	static void checkDirectory(Path root) throws IOException {
		try (var paths = Files.walk(root)) {
			for (var path : paths.toList()) {
				var relative = root.relativize(path).toString();
				if (Files.isSymbolicLink(path)) throw new IOException("Symbolic link in shader sources: " + relative);
				if (Files.isDirectory(path)) continue;
				if (!Files.isRegularFile(path) || !(relative.equals("final.vsh") || relative.equals("final.fsh")
						|| relative.endsWith(".glsl"))) {
					throw new IOException("Unsupported file in final-only pack: " + relative);
				}
			}
		}
		for (String stage : new String[]{"final.vsh", "final.fsh"}) {
			if (!Files.isRegularFile(root.resolve(stage))) throw new IOException("Missing " + stage);
		}
	}

	public static boolean hasFrame(String fragment) {
		return FRAME.matcher(COMMENTS.matcher(fragment).replaceAll(" ")).find();
	}

	static void checkSources(String vertex, String fragment) throws IOException {
		String vs = COMMENTS.matcher(vertex).replaceAll(" ");
		String fs = COMMENTS.matcher(fragment).replaceAll(" ");
		if (OTHER_RESOURCE.matcher(vs).find()) throw new IOException("Unsupported resource in final.vsh");
		var sampler = SAMPLER.matcher(fs);
		if (!sampler.find()) throw new IOException("final.fsh requires colortex0 at set 0, binding 0");
		String remaining = FRAME.matcher(sampler.replaceFirst("")).replaceFirst("");
		if (OTHER_RESOURCE.matcher(remaining).find()) throw new IOException("Unsupported resource in final.fsh");
		var output = COLOR.matcher(remaining);
		if (!output.find() || Pattern.compile("\\bout\\b").matcher(output.replaceFirst("")).find()) {
			throw new IOException("final.fsh requires one vec4 output at location 0");
		}
	}
}
