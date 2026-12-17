package net.irisshaders.iris.shaderpack;

import java.io.IOException;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.nio.file.Path;

/** Standalone checks for the Vulkan post-processing profiles. */
public final class FinalPackContractTest {
	public static void main(String[] args) throws IOException {
		Path root = Path.of(args[0]);
		FinalPackContract.checkDirectory(root);
		String vertex = Files.readString(root.resolve("final.vsh"));
		String fragment = Files.readString(root.resolve("final.fsh"))
			.replace("#include \"/lib/dusk.glsl\"", Files.readString(root.resolve("lib/dusk.glsl")));
		FinalPackContract.checkSources(vertex, fragment);
		reject(vertex, fragment.replace("binding = 0", "binding = 1"));
		reject(vertex, fragment + "\nuniform sampler2D depthtex0;");
		reject(vertex, fragment + "\nlayout(location=1) out vec4 extra;");
		reject(vertex + "\nuniform float time;", fragment);
		reject(vertex, fragment.replace("colortex0", "colortex1"));
		String split = Files.readString(root.resolve("../../IrisSplit/shaders/final.fsh"));
		FinalPackContract.checkSources(vertex, split);
		if (!FinalPackContract.hasFrame(split) || FinalPackContract.hasFrame(fragment + "/*" + split + "*/")) {
			throw new AssertionError("Incorrect frame layout detection");
		}
		reject(vertex, split.replace("binding = 1", "binding = 2"));
		reject(vertex, split.replace("vec4 irisView", "vec3 irisView"));
		reject(vertex, split + "layout(std140,set=0,binding=1) uniform IrisFrame { vec4 irisView; };");
		String depth = Files.readString(root.resolve("../../IrisDepth/shaders/final.fsh"));
		if (!FinalPackContract.checkSources(vertex, depth, false)
				|| FinalPackContract.checkSources(vertex, fragment + "/*" + depth + "*/", false)) {
			throw new AssertionError("Incorrect depth profile detection");
		}
		reject(vertex, depth.replace("binding = 1", "binding = 2"));
		reject(vertex, depth.replace("depthtex0", "depthtex1"));
		reject(vertex, depth + "layout(set=0,binding=1) uniform sampler2D depthtex0;");
		reject(vertex, split + "layout(set=0,binding=1) uniform sampler2D depthtex0;");
		Path hand = root.resolve("../../IrisHandLight/shaders");
		String lightVertex = Files.readString(hand.resolve("final.vsh"));
		String lightFragment = Files.readString(hand.resolve("final.fsh"));
		if (!FinalPackContract.checkSources(lightVertex, lightFragment, false)
				|| !FinalPackContract.hasHandLights(lightFragment)
				|| FinalPackContract.hasHandLights(depth + "/*" + lightFragment + "*/")) {
			throw new AssertionError("Incorrect hand light profile");
		}
		reject(vertex, lightFragment);
		reject(lightVertex, depth);
		reject(lightVertex.replace("binding = 3", "binding = 1"), lightFragment);
		reject(lightVertex, lightFragment.replace("binding = 2", "binding = 3"));
		reject(lightVertex, lightFragment.replace("depthtex0", "depthtex1"));
		reject(lightVertex, lightFragment.replace("vec4 leftLight", "vec3 leftLight"));
		reject(lightVertex, lightFragment + "uniform sampler2D another;");
		Path world = root.resolve("../../IrisWorld/shaders");
		String worldVs = Files.readString(world.resolve("final.vsh"));
		String worldFs = Files.readString(world.resolve("final.fsh"));
		if (!FinalPackContract.checkSources(worldVs, worldFs, false)
				|| !FinalPackContract.hasWorld(worldFs) || FinalPackContract.hasHandLights(worldFs)
				|| FinalPackContract.hasWorld(depth + "/*" + worldFs + "*/")) {
			throw new AssertionError("Incorrect world profile");
		}
		reject(vertex, worldFs);
		reject(worldVs, worldFs.replace("irisMoon", "irisSun"));
		reject(worldVs, worldFs.replace("mat4", "mat3"));
		reject(worldVs, worldFs.replace("binding = 2", "binding = 1"));
		reject(worldVs, worldFs.replace("depthtex0", "depthtex1"));
		reject(worldVs, worldFs + lightFragment.substring(lightFragment.indexOf("layout(std140"), lightFragment.indexOf("};") + 2));
		Path combined = root.resolve("../../IrisCombined/shaders");
		String combinedVs = Files.readString(combined.resolve("final.vsh"));
		String combinedFs = Files.readString(combined.resolve("final.fsh"));
		var inputs = FinalPackContract.bindings(combinedVs, combinedFs, false).inputs();
		if (!inputs.stream().map(input -> input.uniform).toList().equals(java.util.List.of(
				"depthtex0", "IrisWorld", "Projection", "IrisHandLight", "IrisFrame"))) {
			throw new AssertionError("Unexpected layout " + inputs);
		}
		String frameBlock = "layout(std140, set = 0, binding = 5) uniform IrisFrame { vec4 irisView; };";
		for (String fs : new String[]{lightFragment, worldFs, depth}) {
			int slot = fs.equals(depth) ? 2 : 4;
			if (!FinalPackContract.bindings(fs.equals(depth) ? vertex : lightVertex,
					fs + frameBlock.replace("binding = 5", "binding = " + slot), false).frame()) {
				throw new AssertionError("Missing frame at " + slot);
			}
		}
		reject(combinedVs, combinedFs.replace("binding = 4", "binding = 2"));
		reject(combinedVs, combinedFs.replace("binding = 5", "binding = 4"));
		reject(combinedVs, combinedFs.replace("binding = 5", "binding = 6"));
		reject(combinedVs, combinedFs + frameBlock);
		reject(combinedVs, combinedFs.replace("vec4 irisWeather", "vec3 irisWeather"));
		checkLite(root.resolve("../../../tests/fixtures/IrisLite/shaders"), false);
		checkLite(root.resolve("../../IrisLite-Atmosphere/shaders"), true);
		Path bloom = root.resolve("../../IrisBloom/shaders");
		if (!FinalPackContract.checkDirectory(bloom)) throw new AssertionError("Missing half-size override");
		for (String stage : new String[]{"composite", "composite1", "final"}) {
			String vs = Files.readString(bloom.resolve(stage + ".vsh"));
			String fs = Files.readString(bloom.resolve(stage + ".fsh"));
			FinalPackContract.checkSources(vs, fs, stage.equals("composite1"));
			if (stage.equals("composite1")) {
				reject(vs, fs);
				try {
					FinalPackContract.checkSources(vs, fs.replace("binding = 2", "binding = 3"), true);
					throw new AssertionError("Invalid auxiliary binding accepted");
				} catch (IOException expected) {
					// Wrong descriptor slot.
				}
			}
		}
		checkAdapter(root.resolve("../../IrisAmber/shaders"), vertex, fragment);
		checkStagePairs();
		checkArchives(root);
		System.out.println("Final pack contract OK");
	}

	private static void checkAdapter(Path amber, String nativeVertex, String nativeFragment) throws IOException {
		String vs = Files.readString(amber.resolve("final.vsh"));
		String fs = Files.readString(amber.resolve("final.fsh"));
		var direct = VulkanPostAdapter.adapt(nativeVertex, nativeFragment, false, false);
		if (!direct.vertex().equals(nativeVertex) || !direct.fragment().equals(nativeFragment)) {
			throw new AssertionError("Native sources changed");
		}

		var pair = VulkanPostAdapter.adapt(vs, fs, false, false);
		FinalPackContract.checkSources(pair.vertex(), pair.fragment());
		String emitted = pair.fragment();
		if (!FinalPackContract.hasFrame(emitted) || !emitted.contains("irisView.x / irisView.y")
				|| !emitted.contains("gl_FragCoord.xy * irisView.zw") || !emitted.contains("texture(colortex0")
				|| emitted.contains("texture2D") || emitted.contains("gl_FragColor")) {
			throw new AssertionError("Missing or incomplete GLSL 120 adaptation");
		}
		var alias = VulkanPostAdapter.adapt(vs.replace("main()", "main(void)"),
			fs.replace("colortex0", "gcolor").replace("gl_FragColor", "gl_FragData [ 0 ]"), false, false);
		if (!pair.equals(alias)) throw new AssertionError("Legacy aliases differ");

		String modernVertex = """
			#version 330 core
			in vec3 vaPosition;
			in vec2 vaUV0;
			out vec2 uv;
			void main() {
			    uv = vaUV0;
			    gl_Position = vec4(vaPosition.xy * 2.0 - 1.0, 0.0, 1.0);
			}
			""";
		String modernFragment = """
			#version 330 core
			uniform sampler2D colortex0;
			in vec2 uv;
			out vec4 pixel;
			void main() { pixel = texture(colortex0, uv); }
			""";
		var core = VulkanPostAdapter.adapt(modernVertex, modernFragment, true, false);
		FinalPackContract.checkSources(core.vertex(), core.fragment());
		if (!core.fragment().contains("floor(irisView.xy * 0.5)")) throw new AssertionError("Half-size UV");
		var aux = VulkanPostAdapter.adapt(modernVertex, modernFragment.replace("in vec2 uv;",
			"uniform sampler2D colortex1; in vec2 uv;").replace("texture(colortex0, uv)", "texture(colortex0, uv) + texture(colortex1, uv)"), false, true);
		FinalPackContract.checkSources(aux.vertex(), aux.fragment(), true);

		rejectAdaptation(vs, fs.replace("viewWidth", "frameTimeCounter"));
		rejectAdaptation(vs, fs.replace("colortex0", "depthtex0"));
		rejectAdaptation(vs, fs.replace("gl_FragColor", "gl_FragData[1]"));
		rejectAdaptation(vs, fs.replace("gl_FragColor =", "gl_FragData[0] = gl_FragColor ="));
		rejectAdaptation(vs.replace("ftransform()", "ftransform() * 2.0"), fs);
		rejectAdaptation(vs.replace("texcoord", "otherUV"), fs);
		rejectAdaptation(vs, fs.replace("uniform float viewWidth;", "uniform float viewWidth, time;"));
		rejectAdaptation(vs, fs.replace("uniform float viewWidth;", "uniform float viewWidth; uniform float viewWidth;"));
		rejectAdaptation(vs, fs.replace("#version 120", "#version 330 core"));
	}

	private static void rejectAdaptation(String vertex, String fragment) {
		try {
			VulkanPostAdapter.adapt(vertex, fragment, false, false);
			throw new AssertionError("Unsupported adaptation accepted");
		} catch (IOException expected) {
			// Must be rejected before the renderer replaces the active program.
		}
	}

	private static void checkStagePairs() throws IOException {
		Path root = Files.createTempDirectory("iris-stages");
		try {
			Files.createFile(root.resolve("final.vsh"));
			Files.createFile(root.resolve("final.fsh"));
			Files.createFile(root.resolve("composite1.vsh"));
			Files.createFile(root.resolve("composite1.fsh"));
			rejectDirectory(root);
			Files.createFile(root.resolve("composite.vsh"));
			rejectDirectory(root);
			Files.createFile(root.resolve("composite.fsh"));
			if (FinalPackContract.checkDirectory(root)) throw new AssertionError("Unexpected half resolution");
			Files.writeString(root.resolve("shaders.properties"), "size.buffer.colortex1=0.25 0.25");
			rejectDirectory(root);
			Files.delete(root.resolve("shaders.properties"));
			Files.createFile(root.resolve("composite2.fsh"));
			rejectDirectory(root);
		} finally {
			try (var children = Files.list(root)) {
				for (Path child : children.toList()) Files.delete(child);
			}
			Files.delete(root);
		}
	}

	private static void rejectDirectory(Path root) {
		try {
			FinalPackContract.checkDirectory(root);
			throw new AssertionError("Unsupported chain accepted");
		} catch (IOException expected) {
			// Invalid stage order, missing pair or unsupported profile.
		}
	}

	private static void checkLite(Path root, boolean world) throws IOException {
		if (!FinalPackContract.checkDirectory(root)) throw new AssertionError("Expected half-size Bloom");
		var stages = new java.util.ArrayList<FinalPackContract.Bindings>();
		for (String name : new String[]{"composite", "composite1", "final"}) {
			var vertex = Files.readString(root.resolve(name + ".vsh"));
			var fragment = Files.readString(root.resolve(name + ".fsh"))
				.replace("#include \"/lib/dusk.glsl\"", Files.readString(root.resolve("lib/dusk.glsl")));
			boolean aux = name.equals("composite1");
			var adapted = VulkanPostAdapter.adapt(vertex, fragment, name.equals("composite"), aux);
			stages.add(FinalPackContract.bindings(adapted.vertex(), adapted.fragment(), aux));
		}
		if (stages.getLast().fireLights() != world) throw new AssertionError("Fire layout");
		if (world) {
			String vs = Files.readString(root.resolve("final.vsh"));
			String fs = Files.readString(root.resolve("final.fsh"));
			reject(vs, fs.replace("irisFire[3]", "irisFire[4]"));
			var legacy = FinalPackContract.bindings(vs, fs.replace("vec4 irisFire[3];", ""), false);
			if (!legacy.avatarLights() || legacy.fireLights()) throw new AssertionError("Legacy F5 layout");
		}
		if (stages.getLast().avatarLights() != world) throw new AssertionError("Avatar layout");
		if (world) reject(Files.readString(root.resolve("final.vsh")),
			Files.readString(root.resolve("final.fsh")).replace("irisRightEmission", "invalidField"));
		if (stages.getFirst().depth() || !stages.get(1).aux() || stages.getLast().world() != world || !stages.getLast().lights()) {
			throw new AssertionError("Incorrect per-pass layout");
		}
		var expected = new FinalPackContract.Requirements(true, world, true, true, false);
		if (!expected.equals(FinalPackContract.Requirements.of(stages))) throw new AssertionError("IrisLite chain");
		if (FinalPackContract.Requirements.of(java.util.List.of(stages.getLast())).skipUnlit() == world) {
			throw new AssertionError("Hand-only bypass");
		}
		if (FinalPackContract.Requirements.of(java.util.List.of(FinalPackContract.Bindings.COLOR_ONLY,
				stages.getLast())).skipUnlit()) throw new AssertionError("Lost colour pass with empty hands");
	}

	private static void checkArchives(Path root) throws IOException {
		Path packs = Files.createTempDirectory("iris-packs");
		Path zip = packs.resolve("test.ZIP");
		Path broken = Files.writeString(packs.resolve("broken.zip"), "bad zip");
		try {
			for (String prefix : new String[]{"", "wrapped/"}) {
				try (var out = new ZipOutputStream(Files.newOutputStream(zip))) {
					for (String file : new String[]{"final.vsh", "final.fsh", "lib/dusk.glsl"}) {
						out.putNextEntry(new ZipEntry(prefix + "shaders/" + file));
						Files.copy(root.resolve(file), out);
						out.closeEntry();
					}
				}
				var name = FinalPackFiles.list(packs).getFirst();
				var fs = FinalPackFiles.read(packs, name, shaders -> {
					FinalPackContract.checkDirectory(shaders);
					Files.readString(shaders.resolve("lib/dusk.glsl"));
					return shaders.getFileSystem();
				});
				if (fs.isOpen()) throw new AssertionError("ZIP still open");
			}
			try (var out = new ZipOutputStream(Files.newOutputStream(zip))) {
				for (String prefix : new String[]{"a/", "b/"}) {
					out.putNextEntry(new ZipEntry(prefix + "shaders/final.fsh"));
					out.closeEntry();
				}
			}
			if (!FinalPackFiles.list(packs).isEmpty()) throw new AssertionError("Ambiguous archive listed");
			for (String invalid : new String[]{"test.ZIP", "../test.ZIP", "a/../test.ZIP"}) {
				try {
					FinalPackFiles.read(packs, invalid, path -> { throw new AssertionError(invalid); });
					throw new AssertionError(invalid);
				} catch (IOException expected) {
					// Ambiguous or outside the pack directory.
				}
			}
			try (var out = new ZipOutputStream(Files.newOutputStream(zip))) {
				out.putNextEntry(new ZipEntry("shaderpacks/inner.zip"));
				out.closeEntry();
			}
			if (!FinalPackFiles.list(packs).isEmpty()) throw new AssertionError("Distribution archive listed");
			Files.writeString(zip, "bad zip");
			if (!FinalPackFiles.list(packs).isEmpty()) throw new AssertionError("Corrupt archive listed");
		} finally {
			Files.deleteIfExists(zip);
			Files.deleteIfExists(broken);
			Files.deleteIfExists(packs);
		}
	}

	private static void reject(String vertex, String fragment) {
		try {
			FinalPackContract.checkSources(vertex, fragment);
			throw new AssertionError("Expected unsupported shader to be rejected");
		} catch (IOException expected) {
			// The profile must reject these before invoking the driver.
		}
	}
}
