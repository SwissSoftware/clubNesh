package ch.clubnesh.common;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads CSV files as exported by Clubdesk, Excel or ClubNesh: UTF-8 (with or without BOM) or Windows-1252, separator
 * {@code ,} or {@code ;}, fields optionally in double quotes and then possibly spanning several lines.
 */
public final class CsvReader {

	public static final Charset WINDOWS_1252 = Charset.forName("windows-1252");

	/**
	 * A record with its row number as a spreadsheet shows it (1 = header), independent of line breaks inside quoted
	 * fields.
	 */
	public record Row(int line, List<String> fields) {

		public String get(int index) {
			return index < 0 || index >= fields.size() ? "" : fields.get(index);
		}

	}

	public record Result(Charset charset, char separator, List<String> header, List<Row> rows) {
	}

	private CsvReader() {
	}

	public static Result read(byte[] content) {
		Charset charset = StandardCharsets.UTF_8;
		String text;
		try {
			text = StandardCharsets.UTF_8.newDecoder()
				.onMalformedInput(CodingErrorAction.REPORT)
				.onUnmappableCharacter(CodingErrorAction.REPORT)
				.decode(ByteBuffer.wrap(content))
				.toString();
		}
		catch (CharacterCodingException e) {
			charset = WINDOWS_1252;
			text = new String(content, WINDOWS_1252);
		}
		if (text.startsWith("\uFEFF")) {
			text = text.substring(1);
		}
		char separator = separator(text);
		List<Row> all = parse(text, separator);
		if (all.isEmpty()) {
			return new Result(charset, separator, List.of(), List.of());
		}
		List<String> header = all.getFirst().fields().stream().map(String::trim).toList();
		List<Row> rows = all.subList(1, all.size()).stream()
			.filter(r -> r.fields().stream().anyMatch(f -> !f.isBlank()))
			.toList();
		return new Result(charset, separator, header, rows);
	}

	/** The separator occurring more often outside quotes in the first line. */
	static char separator(String text) {
		int commas = 0;
		int semicolons = 0;
		boolean quoted = false;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '"') {
				quoted = !quoted;
			}
			else if (!quoted && (c == '\n' || c == '\r')) {
				break;
			}
			else if (!quoted && c == ',') {
				commas++;
			}
			else if (!quoted && c == ';') {
				semicolons++;
			}
		}
		return semicolons > commas ? ';' : ',';
	}

	static List<Row> parse(String text, char separator) {
		var rows = new ArrayList<Row>();
		var fields = new ArrayList<String>();
		var field = new StringBuilder();
		boolean quoted = false;
		boolean any = false;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (quoted) {
				if (c == '"') {
					if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
						field.append('"');
						i++;
					}
					else {
						quoted = false;
					}
				}
				else if (c != '\r') {
					field.append(c);
				}
				continue;
			}
			if (c == '"') {
				quoted = true;
				any = true;
			}
			else if (c == separator) {
				fields.add(field.toString());
				field.setLength(0);
				any = true;
			}
			else if (c == '\r' || c == '\n') {
				if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
					i++;
				}
				if (any || field.length() > 0) {
					fields.add(field.toString());
					rows.add(new Row(rows.size() + 1, List.copyOf(fields)));
				}
				fields.clear();
				field.setLength(0);
				any = false;
			}
			else {
				field.append(c);
				any = true;
			}
		}
		if (any || field.length() > 0) {
			fields.add(field.toString());
			rows.add(new Row(rows.size() + 1, List.copyOf(fields)));
		}
		return rows;
	}

}
