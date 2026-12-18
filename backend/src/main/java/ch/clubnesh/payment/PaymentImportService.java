package ch.clubnesh.payment;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

import ch.clubnesh.audit.Audit;
import ch.clubnesh.auth.CurrentUser;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.Iban;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.payment.CsvParsers.Mapping;
import ch.clubnesh.payment.Payments.ImportLog;
import ch.clubnesh.payment.Payments.ImportResult;

/**
 * The common pipeline of all formats (task 9.6, design decision 9): duplicate check, automatic allocation by
 * reference, import log and undo.
 */
@Service
@Transactional
public class PaymentImportService {

	private final JdbcClient jdbc;
	private final PaymentService payments;
	private final Audit audit;
	private final JsonMapper json;
	private final Clock clock;

	PaymentImportService(JdbcClient jdbc, PaymentService payments, Audit audit, JsonMapper json, Clock clock) {
		this.jdbc = jdbc;
		this.payments = payments;
		this.audit = audit;
		this.json = json;
		this.clock = clock;
	}

	/** The saved mapping of the account, or one guessed from the header; with the recognized credits. */
	@Transactional(readOnly = true)
	public CsvParsers.Preview preview(byte[] content, UUID accountId, Mapping mapping) {
		requireAccount(accountId);
		return CsvParsers.preview(content, mapping != null ? mapping : savedMapping(accountId).orElse(null));
	}

	public ImportResult importFile(String format, String fileName, byte[] content, UUID accountId, Mapping mapping) {
		if (format == null) {
			throw ApiException.validation("format", "error.payment.format");
		}
		if (content == null || content.length == 0) {
			throw ApiException.validation("file", "error.payment.emptyFile");
		}
		List<ParsedCredit> credits;
		switch (format) {
			case Payments.CAMT -> credits = CamtParser.parse(content);
			case Payments.BANK_CSV -> {
				requireAccount(accountId);
				Mapping m = mapping != null ? mapping : savedMapping(accountId).orElseThrow(
						() -> ApiException.conflict("error.payment.mappingRequired").with("code", "MAPPING_REQUIRED"));
				credits = CsvParsers.bank(content, m);
				if (mapping != null) {
					saveMapping(accountId, mapping);
				}
			}
			case Payments.RAISENOW -> {
				if (accountId != null) {
					requireAccount(accountId);
				}
				credits = CsvParsers.raiseNow(content);
			}
			case Payments.PAYPAL -> {
				if (accountId != null) {
					requireAccount(accountId);
				}
				credits = CsvParsers.payPal(content);
			}
			default -> throw ApiException.validation("format", "error.payment.format");
		}
		// camt: the account follows from the IBAN of the file.
		Map<String, UUID> accounts = new HashMap<>();
		if (Payments.CAMT.equals(format)) {
			for (ParsedCredit c : credits) {
				accounts.computeIfAbsent(c.iban(), iban -> accountByIban(iban).orElseThrow(
						() -> ApiException.of(HttpStatus.BAD_REQUEST, "error.payment.unknownAccount", iban.replaceAll("(.{4})(?!$)", "$1 "))
							.with("code", "UNKNOWN_ACCOUNT").with("iban", iban)));
			}
			if (credits.isEmpty()) {
				accountId = null;
			}
			else if (accounts.size() == 1) {
				accountId = accounts.values().iterator().next();
			}
		}
		UUID user = CurrentUser.get().userId();
		UUID importId = jdbc.sql("""
				INSERT INTO payment_import (club_id, format, file_name, account_id, user_id, user_email, created_at)
				VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id""")
			.params(TenantContext.require(), format, fileName == null ? "" : fileName, accountId, user,
					CurrentUser.get().email(), now())
			.query(UUID.class)
			.single();
		int added = 0;
		int duplicates = 0;
		int assigned = 0;
		int review = 0;
		int payouts = 0;
		Map<String, Integer> occurrences = new HashMap<>();
		boolean bank = Payments.CAMT.equals(format) || Payments.BANK_CSV.equals(format);
		for (ParsedCredit c : credits) {
			UUID account = c.iban() != null ? accounts.get(c.iban()) : accountId;
			String key = dedupKey(format, account, c, occurrences);
			boolean payout = bank && c.collectivePayout();
			Optional<UUID> id = jdbc.sql("""
					INSERT INTO payment (club_id, import_id, account_id, source, method, kind, booking_date, amount, fee,
					    reference, payer_name, payer_address, phone, email, message, external_id, dedup_key, created_by)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, phone_e164(?), ?, ?, ?, ?, ?)
					ON CONFLICT (club_id, dedup_key) DO NOTHING
					RETURNING id""")
				.params(TenantContext.require(), importId, account, format, c.method(),
						payout ? Payments.COLLECTIVE_PAYOUT : Payments.PAYMENT, c.bookingDate(), c.amount(), c.fee(),
						PaymentService.normalizeReference(c.reference()), c.payerName(), c.payerAddress(), c.phone(),
						c.email(), c.message(),
						c.externalId(), key, user)
				.query(UUID.class)
				.optional();
			if (id.isEmpty()) {
				duplicates++;
				continue;
			}
			added++;
			if (payout) {
				payouts++;
			}
			else if (payments.allocateByReference(id.get())) {
				assigned++;
			}
			else {
				review++;
			}
		}
		jdbc.sql("""
				UPDATE payment_import SET new_count = ?, duplicate_count = ?, assigned_count = ?, review_count = ?,
				    payout_count = ? WHERE id = ?""")
			.params(added, duplicates, assigned, review, payouts, importId)
			.update();
		audit.record(Audit.PAYMENT_IMPORT, fileName == null ? format : fileName,
				Map.of("importId", importId.toString(), "format", format, "new", added, "duplicates", duplicates));
		String message = "%d neue Zahlungen, %d bereits vorhanden, %d automatisch zugeordnet, %d zu prüfen"
			.formatted(added, duplicates, assigned, review)
				+ (payouts > 0 ? ", %d Sammelauszahlung%s".formatted(payouts, payouts == 1 ? "" : "en") : "");
		return new ImportResult(importId, format, accountId, added, duplicates, assigned, review, payouts, message);
	}

	@Transactional(readOnly = true)
	public List<ImportLog> logs() {
		return jdbc.sql("""
				SELECT pi.id, pi.format, pi.file_name, pi.account_id, a.label AS account_label, pi.user_email,
				       pi.new_count, pi.duplicate_count, pi.assigned_count, pi.review_count, pi.payout_count,
				       pi.created_at, pi.undone_at
				FROM payment_import pi
				LEFT JOIN payment_account a ON a.id = pi.account_id
				ORDER BY pi.created_at DESC""")
			.query(ImportLog.class)
			.list();
	}

	/** Removes the payments of the import with their allocations; the invoice states follow from the view. */
	public ImportLog undo(UUID importId) {
		var undone = jdbc.sql("SELECT undone_at FROM payment_import WHERE id = ?").param(importId)
			.query((rs, n) -> Optional.ofNullable(rs.getObject(1, OffsetDateTime.class)))
			.optional()
			.orElseThrow(() -> ApiException.notFound("paymentImport"));
		if (undone.isPresent()) {
			throw ApiException.conflict("error.payment.alreadyUndone");
		}
		int removed = jdbc.sql("DELETE FROM payment WHERE import_id = ?").param(importId).update();
		jdbc.sql("UPDATE payment_import SET undone_at = ?, undone_by = ? WHERE id = ?")
			.params(now(), CurrentUser.get().userId(), importId)
			.update();
		audit.record(Audit.PAYMENT_IMPORT_UNDONE, importId.toString(), Map.of("removed", removed));
		return logs().stream().filter(l -> l.id().equals(importId)).findFirst().orElseThrow();
	}

	// ---------------------------------------------------------------- helpers

	/**
	 * The transaction ID of the file or, without one, a hash of account, date, amount, reference and payer (spec
	 * "Doppelte Zahlungen erkennen"). Identical rows in one file are numbered so they are not lost.
	 */
	static String dedupKey(String format, UUID account, ParsedCredit c, Map<String, Integer> occurrences) {
		if (c.externalId() != null && !c.externalId().isBlank()) {
			String family = Payments.CAMT.equals(format) || Payments.BANK_CSV.equals(format) ? "BANK" : format;
			return family + ":" + c.externalId().trim();
		}
		String raw = String.join("|", String.valueOf(account), c.bookingDate().toString(),
				c.amount().stripTrailingZeros().toPlainString(), nz(c.reference()), nz(c.payerName()),
				nz(c.message()));
		String hash = sha256(raw);
		int n = occurrences.merge(hash, 1, Integer::sum);
		return "hash:" + hash + "#" + n;
	}

	private static String sha256(String text) {
		try {
			return HexFormat.of()
				.formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private Optional<UUID> accountByIban(String iban) {
		return jdbc.sql("SELECT id FROM payment_account WHERE iban = ?").param(Iban.normalize(iban)).query(UUID.class)
			.optional();
	}

	private void requireAccount(UUID accountId) {
		if (accountId == null) {
			throw ApiException.validation("accountId", "error.payment.account");
		}
		if (jdbc.sql("SELECT count(*) FROM payment_account WHERE id = ?").param(accountId).query(Long.class)
			.single() == 0) {
			throw ApiException.notFound("account");
		}
	}

	private Optional<Mapping> savedMapping(UUID accountId) {
		return jdbc.sql("SELECT mapping::text FROM csv_import_profile WHERE account_id = ?").param(accountId)
			.query(String.class)
			.optional()
			.map(text -> {
				try {
					return json.readValue(text, Mapping.class);
				}
				catch (Exception e) {
					throw new IllegalStateException(e);
				}
			});
	}

	private void saveMapping(UUID accountId, Mapping mapping) {
		String text;
		try {
			text = json.writeValueAsString(mapping);
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
		jdbc.sql("""
				INSERT INTO csv_import_profile (club_id, account_id, mapping, updated_at) VALUES (?, ?, ?::jsonb, ?)
				ON CONFLICT (club_id, account_id) DO UPDATE SET mapping = excluded.mapping, updated_at = excluded.updated_at""")
			.params(TenantContext.require(), accountId, text, now())
			.update();
	}

	private OffsetDateTime now() {
		return OffsetDateTime.now(clock);
	}

	private static String nz(String s) {
		return s == null ? "" : s.trim();
	}

	static BigDecimal zero() {
		return BigDecimal.ZERO.setScale(2);
	}

}
