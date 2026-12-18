package ch.clubnesh.club;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import ch.clubnesh.audit.Audit;
import ch.clubnesh.auth.AccountMails;
import ch.clubnesh.auth.AuthUser;
import ch.clubnesh.auth.CurrentUser;
import ch.clubnesh.auth.Role;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.PlatformDb;

/**
 * Platform operator actions (spec club-tenancy): create a club with its first admin, list and delete clubs. Runs on
 * the platform connections; the operator never sees club data here.
 */
@Service
public class PlatformClubService {

	private static final Logger log = LoggerFactory.getLogger(PlatformClubService.class);

	private final PlatformDb db;
	private final AccountMails accounts;
	private final Audit audit;
	private final ObjectProvider<ClubDeletionListener> deletionListeners;

	PlatformClubService(PlatformDb db, AccountMails accounts, Audit audit,
			ObjectProvider<ClubDeletionListener> deletionListeners) {
		this.db = db;
		this.accounts = accounts;
		this.audit = audit;
		this.deletionListeners = deletionListeners;
	}

	/** Cleans up what lies outside the database (e.g. export files) when a club is deleted. */
	public interface ClubDeletionListener {

		void clubDeleted(UUID clubId);

	}

	public record ClubSummary(UUID id, String code, String name, OffsetDateTime createdAt) {
	}

	public ClubSummary create(String name, String rawCode, String adminEmail) {
		String code = rawCode == null ? "" : rawCode.trim().toLowerCase(java.util.Locale.ROOT);
		var error = ApiException.validation();
		if (name == null || name.isBlank()) {
			error.field("name", "error.club.name");
		}
		if (!code.matches("^[a-z0-9][a-z0-9-]{1,39}$")) {
			error.field("code", "error.club.code");
		}
		if (adminEmail == null || !adminEmail.contains("@")) {
			error.field("adminEmail", "error.users.email");
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
		ClubSummary club;
		try {
			club = db.tx().execute(s -> {
				var created = db.jdbc()
					.sql("INSERT INTO club (code, name) VALUES (?, ?) RETURNING id, code, name, created_at")
					.params(code, name.trim())
					.query(ClubSummary.class)
					.single();
				UUID adminId = accounts.findOrCreateUser(adminEmail, null);
				db.jdbc().sql("INSERT INTO user_club_role (club_id, user_id, role) VALUES (?, ?, ?)")
					.params(created.id(), adminId, Role.ADMIN.name())
					.update();
				AuthUser operator = CurrentUser.get();
				audit.recordPlatform(created.id(), operator.userId(), operator.email(), Audit.CLUB_CREATED, code,
						Map.of("admin", adminEmail.trim().toLowerCase(java.util.Locale.ROOT)));
				return created;
			});
		}
		catch (DuplicateKeyException e) {
			throw ApiException.conflict("error.club.codeTaken", code).field("code", "error.club.codeTaken", code);
		}
		UUID adminId = accounts.findOrCreateUser(adminEmail, null);
		accounts.invite(adminId, club.id(), club.name());
		return club;
	}

	public List<ClubSummary> list() {
		return db.jdbc().sql("SELECT id, code, name, created_at FROM club ORDER BY name, code")
			.query(ClubSummary.class)
			.list();
	}

	/**
	 * Deletes the club with all its data. {@code confirmCode} must repeat the club's code, so a club is never deleted by
	 * a wrong id alone.
	 */
	public void delete(UUID clubId, String confirmCode) {
		String code = db.jdbc().sql("SELECT code FROM club WHERE id = ?").param(clubId).query(String.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("club"));
		if (!code.equals(confirmCode)) {
			throw ApiException.validation("confirm", "error.club.confirm", code);
		}
		db.jdbc().sql("SELECT delete_club(?)").param(clubId).query(Boolean.class).single();
		deletionListeners.orderedStream().forEach(l -> l.clubDeleted(clubId));
		log.info("Club {} ({}) deleted by {}", code, clubId, CurrentUser.get().email());
	}

}
