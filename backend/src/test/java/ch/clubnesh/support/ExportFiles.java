package ch.clubnesh.support;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipInputStream;

/** Reads a downloaded export ZIP into file name → text (binary files as their size). */
public final class ExportFiles {

	private ExportFiles() {
	}

	public static Map<String, String> read(byte[] zipBytes) throws IOException {
		var files = new LinkedHashMap<String, String>();
		try (var zip = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
			for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
				byte[] bytes = zip.readAllBytes();
				String name = entry.getName();
				files.put(name, name.endsWith(".csv") || name.endsWith(".json")
						? new String(bytes, StandardCharsets.UTF_8) : "<" + bytes.length + " bytes>");
			}
		}
		return files;
	}

}
