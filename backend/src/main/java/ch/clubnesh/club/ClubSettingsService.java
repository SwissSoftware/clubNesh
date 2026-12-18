package ch.clubnesh.club;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Optional;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.common.ApiException;

/** Name, address, contact, invoice texts and logo of the current club (spec club-tenancy, "Vereinseinstellungen"). */
@Service
@Transactional
public class ClubSettingsService {

	public static final int MAX_LOGO_BYTES = 2 * 1024 * 1024;

	private final JdbcClient jdbc;

	ClubSettingsService(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public record Settings(UUID id, String code, String name, String street, String postalCode, String city,
			String contactEmail, String invoiceIntro, String invoiceClosing, boolean hasLogo) {
	}

	public record Logo(byte[] bytes, String contentType) {
	}

	@Transactional(readOnly = true)
	public Settings get() {
		return jdbc.sql("""
				SELECT id, code, name, street, postal_code, city, contact_email, invoice_intro, invoice_closing,
				       logo IS NOT NULL AS has_logo FROM club""")
			.query(Settings.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("club"));
	}

	public Settings update(Settings s) {
		var error = ApiException.validation();
		if (s.name() == null || s.name().isBlank()) {
			error.field("name", "error.club.name");
		}
		if (s.contactEmail() != null && !s.contactEmail().isBlank() && !s.contactEmail().contains("@")) {
			error.field("contactEmail", "error.users.email");
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
		jdbc.sql("""
				UPDATE club SET name = ?, street = ?, postal_code = ?, city = ?, contact_email = ?, invoice_intro = ?,
				       invoice_closing = ?""")
			.params(s.name().trim(), blankToNull(s.street()), blankToNull(s.postalCode()), blankToNull(s.city()),
					blankToNull(s.contactEmail()), blankToNull(s.invoiceIntro()), blankToNull(s.invoiceClosing()))
			.update();
		return get();
	}

	/** Stores a PNG or JPG of at most 2 MB; the content is checked, not only the declared type. */
	public void setLogo(byte[] bytes) {
		if (bytes == null || bytes.length == 0) {
			throw ApiException.validation("logo", "error.logo.type");
		}
		if (bytes.length > MAX_LOGO_BYTES) {
			throw ApiException.validation("logo", "error.logo.tooLarge");
		}
		String type = detectType(bytes);
		try {
			if (type == null || ImageIO.read(new ByteArrayInputStream(bytes)) == null) {
				throw ApiException.validation("logo", "error.logo.type");
			}
		}
		catch (IOException e) {
			throw ApiException.validation("logo", "error.logo.type");
		}
		jdbc.sql("UPDATE club SET logo = ?, logo_content_type = ?").params(bytes, type).update();
	}

	public void deleteLogo() {
		jdbc.sql("UPDATE club SET logo = NULL, logo_content_type = NULL").update();
	}

	@Transactional(readOnly = true)
	public Optional<Logo> logo() {
		return jdbc.sql("SELECT logo, logo_content_type FROM club WHERE logo IS NOT NULL")
			.query((rs, n) -> new Logo(rs.getBytes(1), rs.getString(2)))
			.optional();
	}

	static String detectType(byte[] b) {
		if (b.length > 8 && (b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
			return "image/png";
		}
		if (b.length > 3 && (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xD8 && (b[2] & 0xff) == 0xFF) {
			return "image/jpeg";
		}
		return null;
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}

}
