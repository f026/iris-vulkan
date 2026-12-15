package net.irisshaders.iris.shaderpack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Standalone checks for the example and the single-sampler profile. */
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
		System.out.println("Final pack contract OK");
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
