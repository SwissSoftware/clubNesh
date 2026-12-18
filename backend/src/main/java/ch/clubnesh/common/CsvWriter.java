package ch.clubnesh.common;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * CSV as Excel reads it: UTF-8 with BOM, separator {@code ,}, CRLF, fields quoted when needed (design decision 13).
 */
public final class CsvWriter {

	private final Writer out;

	private CsvWriter(Writer out) {
		this.out = out;
	}

	/** Writes the BOM; closing the CsvWriter does not close {@code stream}. */
	public static CsvWriter open(OutputStream stream) {
		try {
			stream.write(new byte[] { (byte) 0xEF, (byte) 0xBB, (byte) 0xBF });
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return new CsvWriter(new OutputStreamWriter(stream, StandardCharsets.UTF_8));
	}

	public CsvWriter row(List<?> fields) {
		try {
			for (int i = 0; i < fields.size(); i++) {
				if (i > 0) {
					out.write(',');
				}
				out.write(escape(fields.get(i)));
			}
			out.write("\r\n");
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return this;
	}

	public CsvWriter row(Object... fields) {
		return row(List.of(fields));
	}

	public void flush() {
		try {
			out.flush();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	static String escape(Object value) {
		if (value == null) {
			return "";
		}
		String s = value.toString();
		if (s.indexOf(',') >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0 || s.indexOf('\r') >= 0
				|| s.indexOf(';') >= 0) {
			return '"' + s.replace("\"", "\"\"") + '"';
		}
		return s;
	}

}
