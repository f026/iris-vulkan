package net.irisshaders.iris.shaderpack;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class FinalPackFiles {
	private FinalPackFiles() {}

	@FunctionalInterface
	public interface Reader<T> {
		T read(Path shaders) throws IOException;
	}

	private static boolean zip(Path path) {
		return Files.isRegularFile(path) && path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip");
	}

	private static boolean packCandidate(Path path) {
		if (Files.isDirectory(path)) return Files.isDirectory(path.resolve("shaders"));
		if (!zip(path)) return false;
		try {
			// Use the same root discovery as loading, without reading or compiling GLSL.
			return read(path.getParent(), path.getFileName().toString(), root -> true);
		} catch (IOException | RuntimeException invalid) {
			return false;
		}
	}

	public static List<String> list(Path packs) throws IOException {
		Files.createDirectories(packs);
		try (var children = Files.list(packs)) {
			return children.filter(p -> !Files.isSymbolicLink(p))
				.filter(FinalPackFiles::packCandidate)
				.map(p -> p.getFileName().toString()).filter(n -> !n.isBlank())
				.sorted(String.CASE_INSENSITIVE_ORDER).toList();
		}
	}

	/** The reader must consume all sources before the ZIP filesystem closes. */
	public static <T> T read(Path packs, String name, Reader<T> reader) throws IOException {
		var root = packs.toRealPath();
		var path = root.resolve(name).normalize();
		if (!root.equals(path.getParent()) || !path.getFileName().toString().equals(name)
				|| Files.isSymbolicLink(path)) throw new IOException("Invalid pack name");
		if (Files.isDirectory(path)) return reader.read(path.resolve("shaders"));
		if (!zip(path)) throw new IOException("Missing pack " + name);
		try (var fs = FileSystems.newFileSystem(path, Map.of())) {
			var base = fs.getPath("/");
			var shaders = base.resolve("shaders");
			if (Files.isDirectory(shaders)) return reader.read(shaders);
			try (var children = Files.list(base)) {
				var candidates = children.map(p -> p.resolve("shaders")).filter(Files::isDirectory).limit(2).toList();
				if (candidates.size() != 1) throw new IOException("Expected one shaders directory in " + name);
				return reader.read(candidates.getFirst());
			}
		}
	}
}
