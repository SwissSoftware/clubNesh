package ch.clubnesh.club;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.Iban;
import ch.clubnesh.common.TenantContext;

/**
 * Payment accounts of the club (spec club-tenancy, "Zahlungskonten"): several per club, exactly one default account
 * for invoices. The first account becomes the default; the default can only move to another account.
 */
@Service
@Transactional
public class PaymentAccountService {

	private final JdbcClient jdbc;

	PaymentAccountService(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public record Account(UUID id, String label, String iban, boolean qrIban, String holderName, String holderStreet,
			String holderPostalCode, String holderCity, String holderCountry, String referencePrefix,
			boolean isDefault) {
	}

	private static final String SELECT = """
			SELECT id, label, iban, substring(iban, 5, 5)::int BETWEEN 30000 AND 31999 AS qr_iban, holder_name,
			       holder_street, holder_postal_code, holder_city, holder_country, reference_prefix, is_default
			FROM payment_account""";

	@Transactional(readOnly = true)
	public List<Account> list() {
		return jdbc.sql(SELECT + " ORDER BY is_default DESC, label").query(Account.class).list();
	}

	@Transactional(readOnly = true)
	public Account get(UUID id) {
		return jdbc.sql(SELECT + " WHERE id = ?").param(id).query(Account.class).optional()
			.orElseThrow(() -> ApiException.notFound("account"));
	}

	/** The default account for invoices, if the club has one. */
	@Transactional(readOnly = true)
	public Optional<Account> defaultAccount() {
		return jdbc.sql(SELECT + " WHERE is_default").query(Account.class).optional();
	}

	public Account create(Account a) {
		Account v = validate(a);
		boolean first = jdbc.sql("SELECT count(*) FROM payment_account").query(Long.class).single() == 0;
		UUID id;
		try {
			id = jdbc.sql("""
					INSERT INTO payment_account (club_id, label, iban, holder_name, holder_street, holder_postal_code,
					    holder_city, holder_country, reference_prefix, is_default)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, false) RETURNING id""")
				.params(TenantContext.require(), v.label(), v.iban(), v.holderName(), v.holderStreet(),
						v.holderPostalCode(), v.holderCity(), v.holderCountry(), v.referencePrefix())
				.query(UUID.class)
				.single();
		}
		catch (DuplicateKeyException e) {
			throw ApiException.validation("iban", "error.account.duplicate");
		}
		if (first || a.isDefault()) {
			makeDefault(id);
		}
		return get(id);
	}

	/** Updates an account; on invalid input nothing changes (scenario "Ungültige IBAN"). */
	public Account update(UUID id, Account a) {
		Account before = get(id);
		Account v = validate(a);
		try {
			jdbc.sql("""
					UPDATE payment_account SET label = ?, iban = ?, holder_name = ?, holder_street = ?,
					    holder_postal_code = ?, holder_city = ?, holder_country = ?, reference_prefix = ? WHERE id = ?""")
				.params(v.label(), v.iban(), v.holderName(), v.holderStreet(), v.holderPostalCode(), v.holderCity(),
						v.holderCountry(), v.referencePrefix(), id)
				.update();
		}
		catch (DuplicateKeyException e) {
			throw ApiException.validation("iban", "error.account.duplicate");
		}
		if (a.isDefault() && !before.isDefault()) {
			makeDefault(id);
		}
		else if (!a.isDefault() && before.isDefault()) {
			throw ApiException.validation("isDefault", "error.account.defaultRequired");
		}
		return get(id);
	}

	public void delete(UUID id) {
		Account account = get(id);
		long count = jdbc.sql("SELECT count(*) FROM payment_account").query(Long.class).single();
		if (account.isDefault() && count > 1) {
			throw ApiException.conflict("error.account.deleteDefault");
		}
		jdbc.sql("DELETE FROM payment_account WHERE id = ?").param(id).update();
	}

	private void makeDefault(UUID id) {
		jdbc.sql("UPDATE payment_account SET is_default = false WHERE is_default AND id <> ?").param(id).update();
		jdbc.sql("UPDATE payment_account SET is_default = true WHERE id = ?").param(id).update();
	}

	private static Account validate(Account a) {
		var error = ApiException.validation();
		String iban = Iban.normalize(a.iban());
		if (a.label() == null || a.label().isBlank()) {
			error.field("label", "error.account.label");
		}
		if (!Iban.isValid(iban)) {
			error.field("iban", "error.account.iban");
		}
		if (a.holderName() == null || a.holderName().isBlank()) {
			error.field("holderName", "error.account.holder");
		}
		if (a.holderPostalCode() == null || a.holderPostalCode().isBlank() || a.holderCity() == null
				|| a.holderCity().isBlank()) {
			error.field("holderCity", "error.account.holderAddress");
		}
		String prefix = a.referencePrefix() == null || a.referencePrefix().isBlank() ? null
				: a.referencePrefix().replace(" ", "");
		if (prefix != null && !prefix.matches("[0-9]{1,16}")) {
			error.field("referencePrefix", "error.account.prefix");
		}
		if (prefix != null && Iban.isValid(iban) && !Iban.isQrIban(iban)) {
			error.field("referencePrefix", "error.account.prefixNeedsQrIban");
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
		String country = a.holderCountry() == null || a.holderCountry().isBlank() ? "CH"
				: a.holderCountry().trim().toUpperCase(java.util.Locale.ROOT);
		return new Account(a.id(), a.label().trim(), iban, Iban.isQrIban(iban), a.holderName().trim(),
				blankToNull(a.holderStreet()), a.holderPostalCode().trim(), a.holderCity().trim(), country, prefix,
				a.isDefault());
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}

}
