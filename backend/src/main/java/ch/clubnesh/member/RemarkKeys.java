package ch.clubnesh.member;

import java.util.List;
import java.util.Locale;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.TenantContext;

/**
 * Assignment of "Schlüssel: Wert" lines in Clubdesk remarks to guardians or custom fields (spec member-management,
 * "Clubdesk-Format importieren"). Until the club saves its own, Mama and Tata are guardians and Schuhgrösse a custom
 * field.
 */
@Service
@Transactional
public class RemarkKeys {

	public enum Target {
		GUARDIAN, CUSTOM_FIELD, REMARK
	}

	/** {@code value}: relation for guardians, field name for custom fields. */
	public record RemarkKey(String key, Target target, String value) {
	}

	static final List<RemarkKey> DEFAULTS = List.of(new RemarkKey("Mama", Target.GUARDIAN, "Mutter"),
			new RemarkKey("Tata", Target.GUARDIAN, "Vater"),
			new RemarkKey("Schuhgrösse", Target.CUSTOM_FIELD, "Schuhgrösse"));

	private final JdbcClient jdbc;

	RemarkKeys(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Transactional(readOnly = true)
	public List<RemarkKey> list() {
		var rows = jdbc.sql("SELECT key, target, value FROM member_import_remark_key ORDER BY lower(key)")
			.query((rs, n) -> new RemarkKey(rs.getString(1), Target.valueOf(rs.getString(2)), rs.getString(3)))
			.list();
		if (rows.isEmpty()) {
			return DEFAULTS;
		}
		return rows.stream().filter(k -> !k.key().equals(SAVED_MARKER)).toList();
	}

	/** Replaces the assignment. An empty list means: no keys are split off. */
	public List<RemarkKey> save(List<RemarkKey> keys) {
		var error = ApiException.validation();
		for (int i = 0; i < keys.size(); i++) {
			var k = keys.get(i);
			if (k.key() == null || k.key().isBlank() || k.key().contains(":") || k.key().trim().equals(SAVED_MARKER)) {
				error.field("keys[" + i + "].key", "error.remarkKey.key");
			}
			if (k.target() == null) {
				error.field("keys[" + i + "].target", "error.remarkKey.target");
			}
			else if (k.target() != Target.REMARK && (k.value() == null || k.value().isBlank())) {
				error.field("keys[" + i + "].value", "error.remarkKey.value");
			}
		}
		if (keys.stream().map(k -> k.key() == null ? "" : k.key().trim().toLowerCase(Locale.ROOT)).distinct().count()
				!= keys.size()) {
			error.field("keys", "error.remarkKey.duplicate");
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
		jdbc.sql("DELETE FROM member_import_remark_key").update();
		// A marker row keeps "nothing assigned" apart from "never saved".
		var stored = keys.isEmpty() ? List.of(new RemarkKey(SAVED_MARKER, Target.REMARK, null)) : keys;
		for (var k : stored) {
			jdbc.sql("INSERT INTO member_import_remark_key (club_id, key, target, value) VALUES (?, ?, ?, ?)")
				.params(TenantContext.require(), k.key().trim(), k.target().name(),
						k.value() == null || k.value().isBlank() ? null : k.value().trim())
				.update();
		}
		return list();
	}

	/** Stored when the club saves an empty assignment, so the defaults no longer apply. */
	private static final String SAVED_MARKER = "*";

}
