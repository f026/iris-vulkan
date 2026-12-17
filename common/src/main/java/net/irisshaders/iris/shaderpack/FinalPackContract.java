package net.irisshaders.iris.shaderpack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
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
		"layout\\s*\\(\\s*std140\\s*,\\s*set\\s*=\\s*0\\s*,\\s*binding\\s*=\\s*([0-9])\\s*\\)\\s*uniform\\s+IrisHandLight\\s*\\{"
			+ "\\s*vec4\\s+leftLight\\s*;\\s*vec4\\s+rightLight\\s*;\\s*\\}\\s*;");
	private static final Pattern WORLD = Pattern.compile(
		"layout\\s*\\(\\s*std140\\s*,\\s*set\\s*=\\s*0\\s*,\\s*binding\\s*=\\s*2\\s*\\)\\s*uniform\\s+IrisWorld\\s*\\{"
			+ "\\s*mat4\\s+irisViewRotation\\s*;\\s*vec4\\s+irisCameraTime\\s*;\\s*vec4\\s+irisCameraLowTick\\s*;"
			+ "\\s*vec4\\s+irisSun\\s*;\\s*vec4\\s+irisMoon\\s*;\\s*vec4\\s+irisWeather\\s*;"
			+ "(?:\\s*vec4\\s+(irisLeftPosition)\\s*;\\s*vec4\\s+irisRightPosition\\s*;"
			+ "\\s*vec4\\s+irisLeftEmission\\s*;\\s*vec4\\s+irisRightEmission\\s*;"
			+ "(?:\\s*vec4\\s+(irisFire)\\s*\\[\\s*3\\s*\\]\\s*;)?)?\\s*\\}\\s*;");
	private static final Pattern PROJECTION = Pattern.compile(
		"layout\\s*\\(\\s*std140\\s*,\\s*set\\s*=\\s*0\\s*,\\s*binding\\s*=\\s*3\\s*\\)\\s*uniform\\s+Projection\\s*\\{\\s*mat4\\s+ProjMat\\s*;\\s*\\}\\s*;");
	private static final Pattern FRAME = Pattern.compile(
		"layout\\s*\\(\\s*std140\\s*,\\s*set\\s*=\\s*0\\s*,\\s*binding\\s*=\\s*([0-9])\\s*\\)\\s*uniform\\s+IrisFrame\\s*\\{\\s*vec4\\s+irisView\\s*;\\s*\\}\\s*;");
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

	static boolean hasWorld(String fragment) {
		return WORLD.matcher(withoutComments(fragment)).find();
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

	/** Entries follow the colour sampler at binding zero in RenderPearl layout order. */
	public enum Input {
		DEPTH_TEXTURE("depthtex0", true), WORLD_DATA("IrisWorld", false),
		HAND_DATA("IrisHandLight", false), CAMERA("Projection", false),
		FRAME_DATA("IrisFrame", false), AUX_TEXTURE("colortex1", true);

		public final String uniform;
		public final boolean sampler;

		Input(String uniform, boolean sampler) {
			this.uniform = uniform;
			this.sampler = sampler;
		}
	}

	public record Bindings(List<Input> inputs, boolean avatarLights, boolean fireLights) {
		public Bindings(List<Input> inputs) { this(inputs, false, false); }
		public static final Bindings COLOR_ONLY = new Bindings(List.of());

		public Bindings {
			inputs = List.copyOf(inputs);
		}

		public boolean depth() { return inputs.contains(Input.DEPTH_TEXTURE); }
		public boolean world() { return inputs.contains(Input.WORLD_DATA); }
		public boolean lights() { return inputs.contains(Input.HAND_DATA); }
		public boolean frame() { return inputs.contains(Input.FRAME_DATA); }
		public boolean aux() { return inputs.contains(Input.AUX_TEXTURE); }
	}

	/** Computed once per chain. Individual passes keep their own ordered bindings. */
	public record Requirements(boolean depth, boolean world, boolean lights, boolean frame, boolean skipUnlit) {
		public static Requirements of(List<Bindings> stages) {
			boolean depth = false, world = false, lights = false, frame = false;
			for (var stage : stages) {
				depth |= stage.depth();
				world |= stage.world();
				lights |= stage.lights();
				frame |= stage.frame();
			}
			// Only the legacy single-pass hand-light profile can bypass the entire chain.
			return new Requirements(depth, world, lights, frame, stages.size() == 1 && lights && !world && !frame);
		}
	}

	static boolean checkSources(String vertex, String fragment, boolean aux) throws IOException {
		return bindings(vertex, fragment, aux).depth();
	}

	static Bindings bindings(String vertex, String fragment, boolean aux) throws IOException {
		String vs = withoutComments(vertex);
		String fs = withoutComments(fragment);
		var sampler = SAMPLER.matcher(fs);
		if (!sampler.find()) throw new IOException("Fragment stage requires colortex0 at set 0, binding 0");
		String remaining = sampler.replaceFirst("");
		var inputs = new ArrayList<Input>(5);
		boolean depth = DEPTH.matcher(remaining).find();
		if (depth) {
			if (aux) throw new IOException("depthtex0 conflicts with the colortex1 input layout");
			inputs.add(Input.DEPTH_TEXTURE);
			remaining = DEPTH.matcher(remaining).replaceFirst("");
		}
		var worldBlock = WORLD.matcher(remaining);
		boolean world = worldBlock.find();
		boolean avatarLights = world && worldBlock.group(1) != null;
		var hand = LIGHTS.matcher(remaining);
		boolean lights = hand.find();
		if (world || lights) {
			if (!depth || !PROJECTION.matcher(vs).find()) {
				throw new IOException("World and hand data require depthtex0 and vertex Projection at binding 3");
			}
			vs = PROJECTION.matcher(vs).replaceFirst("");
			inputs.add(world ? Input.WORLD_DATA : Input.HAND_DATA);
			inputs.add(Input.CAMERA);
			if (lights) {
				if (world) inputs.add(Input.HAND_DATA);
				checkSlot(inputs, Input.HAND_DATA, hand.group(1));
				remaining = hand.replaceFirst("");
			}
			if (world) remaining = WORLD.matcher(remaining).replaceFirst("");
		}
		if (OTHER_RESOURCE.matcher(vs).find()) throw new IOException("Unsupported resource in vertex stage");
		var frame = FRAME.matcher(remaining);
		if (frame.find()) {
			inputs.add(Input.FRAME_DATA);
			checkSlot(inputs, Input.FRAME_DATA, frame.group(1));
			remaining = frame.replaceFirst("");
		}
		if (aux) {
			if (!inputs.contains(Input.FRAME_DATA) || !AUX.matcher(remaining).find()) {
				throw new IOException("Expected IrisFrame and colortex1 at set 0, binding 2");
			}
			inputs.add(Input.AUX_TEXTURE);
			remaining = AUX.matcher(remaining).replaceFirst("");
		}
		if (OTHER_RESOURCE.matcher(remaining).find()) throw new IOException("Unsupported resource in fragment stage");
		var output = COLOR.matcher(remaining);
		if (!output.find() || Pattern.compile("\\bout\\b").matcher(output.replaceFirst("")).find()) {
			throw new IOException("Fragment stage requires one vec4 output at location 0");
		}
		return new Bindings(inputs, avatarLights, avatarLights && worldBlock.group(2) != null);
	}

	private static void checkSlot(List<Input> inputs, Input input, String declared) throws IOException {
		int slot = inputs.indexOf(input) + 1;
		if (Integer.parseInt(declared) != slot) throw new IOException(input.uniform + " requires binding " + slot);
	}
}
