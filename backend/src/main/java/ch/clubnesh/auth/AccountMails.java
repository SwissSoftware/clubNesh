package ch.clubnesh.auth;

import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ch.clubnesh.auth.OneTimeTokenService.Purpose;
import ch.clubnesh.common.PlatformDb;
import ch.clubnesh.common.Texts;
import ch.clubnesh.mail.MailOutbox;
import ch.clubnesh.mail.OutgoingMail;

/**
 * Invitations and password reset mails. Accounts are global: inviting an e-mail that already has an account only
 * informs the person; a new account gets a link to set the password.
 */
@Service
public class AccountMails {

	private final PlatformDb db;
	private final OneTimeTokenService tokens;
	private final MailOutbox outbox;
	private final Texts texts;
	private final String appUrl;

	AccountMails(PlatformDb db, OneTimeTokenService tokens, MailOutbox outbox, Texts texts,
			@Value("${clubnesh.app-url}") String appUrl) {
		this.db = db;
		this.tokens = tokens;
		this.outbox = outbox;
		this.texts = texts;
		this.appUrl = appUrl;
	}

	/** Finds or creates the account for {@code email}; returns its id. */
	public UUID findOrCreateUser(String rawEmail, String displayName) {
		String email = LoginService.normalize(rawEmail);
		return db.jdbc().sql("""
				INSERT INTO app_user (email, display_name) VALUES (?, ?)
				ON CONFLICT (email) DO UPDATE SET display_name = coalesce(app_user.display_name, excluded.display_name)
				RETURNING id""")
			.params(email, displayName)
			.query(UUID.class)
			.single();
	}

	/** Invitation to {@code clubName}, with a password link if the account has no password yet. */
	public void invite(UUID userId, UUID clubId, String clubName) {
		var user = user(userId);
		String body;
		if (user.passwordHash() == null) {
			String link = link(tokens.issue(userId, Purpose.INVITATION));
			body = texts.get("mail.invitation.body", clubName, link);
		}
		else {
			body = texts.get("mail.invitation.existing.body", clubName, appUrl);
		}
		var mail = new OutgoingMail(clubId, "INVITATION", userId, user.email(), null,
				texts.get("mail.invitation.subject", clubName), body);
		// Inside a club transaction the mail is only sent if the invitation is committed.
		if (clubId != null && TransactionSynchronizationManager.isActualTransactionActive()) {
			outbox.queue(mail);
		}
		else {
			outbox.queuePlatform(mail);
		}
	}

	/** Reset mail if the e-mail has an account; silent otherwise, so the answer reveals nothing. */
	public void requestPasswordReset(String rawEmail) {
		Optional<UUID> user = db.jdbc().sql("SELECT id FROM app_user WHERE email = ?")
			.param(LoginService.normalize(rawEmail))
			.query(UUID.class)
			.optional();
		user.ifPresent(this::sendPasswordReset);
	}

	void sendPasswordReset(UUID userId) {
		var user = user(userId);
		String link = link(tokens.issue(userId, Purpose.PASSWORD_RESET));
		outbox.queuePlatform(new OutgoingMail(null, "PASSWORD_RESET", userId, user.email(), null,
				texts.get("mail.reset.subject"), texts.get("mail.reset.body", link)));
	}

	/** A new link for an expired one, of the same kind. */
	void renew(UUID userId, Purpose purpose) {
		if (purpose == Purpose.PASSWORD_RESET) {
			sendPasswordReset(userId);
			return;
		}
		var user = user(userId);
		String link = link(tokens.issue(userId, Purpose.INVITATION));
		outbox.queuePlatform(new OutgoingMail(null, "INVITATION", userId, user.email(), null,
				texts.get("mail.invitation.renewed.subject"), texts.get("mail.invitation.renewed.body", link)));
	}

	private String link(String token) {
		return appUrl + "/#/token/" + token;
	}

	private record User(String email, String passwordHash) {
	}

	private User user(UUID id) {
		return db.jdbc().sql("SELECT email, password_hash FROM app_user WHERE id = ?").param(id).query(User.class).single();
	}

}
