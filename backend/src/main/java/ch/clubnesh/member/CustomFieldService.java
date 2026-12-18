package ch.clubnesh.member;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.TenantContext;

/** Club-defined member fields such as "Schuhgrösse" (spec member-management, "Zusatzfelder"). */
@Service
@Transactional
public class CustomFieldService {

	public enum Type {
		TEXT, NUMBER, DATE, CHOICE
	}

	public record CustomField(UUID id, String name, String type, List<String> options, int position) {
	}

	private final JdbcClient jdbc;

	CustomFieldService(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Transactional(readOnly = true)
	public List<CustomField> list() {
		return jdbc.sql("SELECT id, name, type, options, position FROM custom_field ORDER BY position, name")
			.query((rs, n) -> new CustomField(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("type"),
					List.of((String[]) rs.getArray("options").getArray()), rs.getInt("position")))
			.list();
	}

	public CustomField create(String name, String type, List<String> options) {
		Type t = parseType(type);
		if (name == null || name.isBlank()) {
			throw ApiException.validation("name", "error.customField.name");
		}
		try {
			UUID id = jdbc.sql("""
					INSERT INTO custom_field (club_id, name, type, options, position)
					VALUES (?, ?, ?, ?, (SELECT coalesce(max(position), 0) + 1 FROM custom_field)) RETURNING id""")
				.params(TenantContext.require(), name.trim(), t.name(),
						(options == null ? List.<String>of() : options).toArray(String[]::new))
				.query(UUID.class)
				.single();
			return get(id);
		}
		catch (DuplicateKeyException e) {
			throw ApiException.validation("name", "error.customField.duplicate");
		}
	}

	/** Field by name, created as text field if missing (import of remark keys). */
	public CustomField findOrCreate(String name, String type) {
		return list().stream().filter(f -> f.name().equalsIgnoreCase(name)).findFirst()
			.orElseGet(() -> create(name, type, List.of()));
	}

	public void delete(UUID id) {
		if (jdbc.sql("DELETE FROM custom_field WHERE id = ?").param(id).update() == 0) {
			throw ApiException.notFound("customField");
		}
	}

	CustomField get(UUID id) {
		return list().stream().filter(f -> f.id().equals(id)).findFirst()
			.orElseThrow(() -> ApiException.notFound("customField"));
	}

	/** The value in its stored text form, or a validation error for field {@code customFields.<name>}. */
	static String normalize(CustomField field, String raw) {
		String value = raw == null ? "" : raw.trim();
		if (value.isEmpty()) {
			return null;
		}
		String key = "customFields." + field.name();
		switch (Type.valueOf(field.type())) {
			case NUMBER -> {
				try {
					return new BigDecimal(value.replace(',', '.').replace("'", "")).stripTrailingZeros().toPlainString();
				}
				catch (NumberFormatException e) {
					throw ApiException.validation(key, "error.customField.number");
				}
			}
			case DATE -> {
				try {
					return parseDate(value).toString();
				}
				catch (java.time.DateTimeException | NumberFormatException e) {
					throw ApiException.validation(key, "error.customField.date");
				}
			}
			case CHOICE -> {
				if (!field.options().contains(value)) {
					throw ApiException.validation(key, "error.customField.choice");
				}
				return value;
			}
			default -> {
				return value;
			}
		}
	}

	static LocalDate parseDate(String value) {
		if (value.matches("\\d{1,2}\\.\\d{1,2}\\.\\d{4}")) {
			String[] p = value.split("\\.");
			return LocalDate.of(Integer.parseInt(p[2]), Integer.parseInt(p[1]), Integer.parseInt(p[0]));
		}
		return LocalDate.parse(value);
	}

	private static Type parseType(String type) {
		try {
			return Type.valueOf(type == null ? "" : type.toUpperCase(java.util.Locale.ROOT));
		}
		catch (IllegalArgumentException e) {
			throw ApiException.validation("type", "error.customField.type");
		}
	}

}
