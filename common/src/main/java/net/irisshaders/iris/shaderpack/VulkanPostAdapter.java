package net.irisshaders.iris.shaderpack;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** Adapts only the flat fullscreen interface after JCPP. Never discard arbitrary vertex code. */
final class VulkanPostAdapter {
	record Sources(String vertex, String fragment) {}

	private static final Pattern VERSION = Pattern.compile(
		"^\\s*#version[ \\t]+(120|330)(?:[ \\t]+(core|compatibility))?[ \\t]*\\R");
	private static final Pattern DECLARATION = Pattern.compile(
		"\\s*(uniform|varying|in|out)\\s+(\\w+)\\s+([a-zA-Z_]\\w*)\\s*;");
	private static final Pattern NATIVE = Pattern.compile("\\blayout\\s*\\([^)]*\\bbinding\\s*=");
	private static final Pattern LEGACY_COLOR = Pattern.compile("\\bgl_FragColor\\b");
	private static final Pattern LEGACY_DATA = Pattern.compile("\\bgl_FragData\\s*\\[\\s*0\\s*\\]");
	private static final Pattern BAD_INTERFACE = Pattern.compile("\\b(gl_FragData|gl_FragColor|varying|uniform|layout)\\b");
	private static final Pattern RESERVED = Pattern.compile("\\b(IrisFrame|irisView|irisPostColor)\\b");
	private static final String VERTEX = """
		#version 460 core
		void main() {
		    vec2 p = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
		    gl_Position = vec4(2.0 * p - 1.0, 0.5, 1.0);
		}
		""";

	private VulkanPostAdapter() {}

	static Sources adapt(String vertex, String fragment, boolean halfOutput, boolean aux) throws IOException {
		String fs = FinalPackContract.withoutComments(fragment);
		if (NATIVE.matcher(fs).find()) return new Sources(vertex, fragment);
		String vs = FinalPackContract.withoutComments(vertex);
		var version = VERSION.matcher(fs);
		var vertexVersion = VERSION.matcher(vs);
		if (!version.find() || !vertexVersion.find() || !version.group(1).equals(vertexVersion.group(1))
				|| !java.util.Objects.equals(version.group(2), vertexVersion.group(2))) {
			throw new IOException("Expected matching GLSL 120 or 330 fullscreen stages, or explicit Vulkan bindings");
		}
		boolean legacy = version.group(1).equals("120") || "compatibility".equals(version.group(2));
		fs = fs.substring(version.end());
		if (fs.contains("#") || RESERVED.matcher(fs).find()) {
			throw new IOException("Unsupported preprocessor directive or reserved Vulkan interface name");
		}

		Set<String> names = new HashSet<>();
		String sampler = null;
		String uv = null;
		String output = null;
		boolean second = false;
		StringBuilder globals = new StringBuilder();
		var declaration = DECLARATION.matcher(fs);
		int offset = 0;
		while (declaration.region(offset, fs.length()).lookingAt()) {
			String qualifier = declaration.group(1);
			String type = declaration.group(2);
			String name = declaration.group(3);
			offset = declaration.end();
			if (!names.add(name)) throw new IOException("Duplicate interface name: " + name);
			if (qualifier.equals("uniform") && type.equals("sampler2D")) {
				if (name.equals("colortex1") && aux) second = true;
				else if ((name.equals("colortex0") || name.equals("gcolor")) && sampler == null) sampler = name;
				else throw new IOException("Unsupported or duplicate sampler: " + name);
			} else if (qualifier.equals("uniform") && type.equals("float")) {
				String value = switch (name) {
					case "viewWidth" -> "irisView.x";
					case "viewHeight" -> "irisView.y";
					case "aspectRatio" -> "irisView.x / irisView.y";
					default -> throw new IOException("Unsupported float uniform: " + name);
				};
				globals.append("float ").append(name).append(" = ").append(value).append(";\n");
			} else if (qualifier.equals(legacy ? "varying" : "in") && type.equals("vec2") && uv == null) {
				uv = name;
			} else if (!legacy && qualifier.equals("out") && type.equals("vec4") && output == null) {
				output = name;
			} else {
				throw new IOException("Unsupported declaration: " + declaration.group().strip());
			}
		}
		if (sampler == null || second != aux) throw new IOException("Expected colortex0/gcolor" + (aux ? " and colortex1" : ""));
		checkVertex(vs.substring(vertexVersion.end()), legacy, uv);
		if (uv != null) {
			String coord = halfOutput ? "gl_FragCoord.xy / max(floor(irisView.xy * 0.5), vec2(1.0))"
				: "gl_FragCoord.xy * irisView.zw";
			globals.append("vec2 ").append(uv).append(" = ").append(coord).append(";\n");
		}
		String body = fs.substring(offset);
		if (legacy) {
			boolean color = LEGACY_COLOR.matcher(body).find();
			if (color == LEGACY_DATA.matcher(body).find()) throw new IOException("Expected gl_FragColor or gl_FragData[0]");
			output = "irisPostColor";
			body = (color ? LEGACY_COLOR : LEGACY_DATA).matcher(body).replaceAll(output);
			body = body.replaceAll("\\btexture2D(?=\\s*\\()", "texture");
		}
		if (output == null || BAD_INTERFACE.matcher(body).find()) {
			throw new IOException("Expected one color output and all interface declarations before functions");
		}
		if (sampler.equals("gcolor")) {
			if (Pattern.compile("\\bcolortex0\\b").matcher(fs).find()) throw new IOException("Conflicting gcolor and colortex0");
			body = body.replaceAll("\\bgcolor\\b", "colortex0");
		}
		StringBuilder glsl = new StringBuilder("#version 460 core\n")
			.append("layout(set=0,binding=0) uniform sampler2D colortex0;\n");
		if (!globals.isEmpty() || aux) glsl.append("layout(std140,set=0,binding=1) uniform IrisFrame { vec4 irisView; };\n");
		if (aux) glsl.append("layout(set=0,binding=2) uniform sampler2D colortex1;\n");
		glsl.append("layout(location=0) out vec4 ").append(output).append(";\n").append(globals).append(body);
		return new Sources(VERTEX, glsl.toString());
	}

	private static void checkVertex(String source, boolean legacy, String uv) throws IOException {
		// Compare complete templates. Preserve whitespace between identifiers so "a b" never becomes "ab".
		String code = compact(source).replace("void main(void)", "void main()");
		String prefix = legacy ? "" : "in vec3 vaPosition;";
		if (uv != null) prefix += (legacy ? "varying vec2 " : "in vec2 vaUV0;out vec2 ") + uv + ";";
		String position = legacy ? "gl_Position=ftransform();" : "gl_Position=vec4(vaPosition.xy*2.0-1.0,0.0,1.0);";
		String coord = uv == null ? "" : uv + (legacy ? "=gl_MultiTexCoord0.xy;" : "=vaUV0;");
		String main = prefix + "void main(){";
		if (!code.equals(main + position + coord + "}") && !code.equals(main + coord + position + "}")) {
			throw new IOException("Unsupported vertex logic: expected a fullscreen pass-through with matching vec2 UV");
		}
	}

	private static String compact(String code) {
		return code.strip().replaceAll("\\s+", " ").replaceAll("(?<=\\W) | (?=\\W)", "");
	}
}
