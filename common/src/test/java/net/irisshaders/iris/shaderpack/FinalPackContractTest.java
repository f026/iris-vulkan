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
		checkStagePairs();
		checkArchives(root);
		System.out.println("Final pack contract OK");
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

	private static void checkArchives(Path root) throws IOException {
		Path packs = Files.createTempDirectory("iris-packs");
		Path zip = packs.resolve("test.ZIP");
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
			for (String invalid : new String[]{"test.ZIP", "../test.ZIP", "a/../test.ZIP"}) {
				try {
					FinalPackFiles.read(packs, invalid, path -> { throw new AssertionError(invalid); });
					throw new AssertionError(invalid);
				} catch (IOException expected) {
					// Ambiguous or outside the pack directory.
				}
			}
		} finally {
			Files.deleteIfExists(zip);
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
