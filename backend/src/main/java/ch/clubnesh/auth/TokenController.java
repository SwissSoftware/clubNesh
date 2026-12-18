package ch.clubnesh.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.PlatformDb;

/**
 * Invitation and password reset links (spec access-control, "Einladung und Passwort-Reset"). Setting the password
 * activates the account and logs the user in.
 */
@RestController
@RequestMapping("/api/auth")
class TokenController {

	private final OneTimeTokenService tokens;
	private final AccountMails mails;
	private final PasswordService passwords;
	private final SessionService sessions;
	private final AuthController auth;
	private final PlatformDb db;

	TokenController(OneTimeTokenService tokens, AccountMails mails, PasswordService passwords,
			SessionService sessions, AuthController auth, PlatformDb db) {
		this.tokens = tokens;
		this.mails = mails;
		this.passwords = passwords;
		this.sessions = sessions;
		this.auth = auth;
		this.db = db;
	}

	record TokenInfo(String purpose, String email) {
	}

	record SetPassword(String password) {
	}

	record EmailRequest(String email) {
	}

	@GetMapping("/tokens/{token}")
	TokenInfo check(@PathVariable String token) {
		var valid = tokens.check(token);
		return new TokenInfo(valid.purpose().name(), valid.email());
	}

	@PostMapping("/tokens/{token}")
	AuthController.LoginResponse setPassword(@PathVariable String token, @RequestBody SetPassword request) {
		var valid = tokens.check(token);
		String hash = passwords.hashNew(request.password());
		return db.tx().execute(s -> {
			if (!tokens.markUsed(valid.id())) {
				throw ApiException.notFound("token");
			}
			db.jdbc().sql("UPDATE app_user SET password_hash = ? WHERE id = ?").params(hash, valid.userId()).update();
			return auth.loginResponse(valid.userId(), sessions.start(valid.userId()));
		});
	}

	/** Sends a new link for an expired one (scenario "Abgelaufener Link"). */
	@PostMapping("/tokens/{token}/renew")
	ResponseEntity<Void> renew(@PathVariable String token) {
		var expired = tokens.expired(token);
		mails.renew(expired.userId(), expired.purpose());
		return ResponseEntity.status(HttpStatus.ACCEPTED).build();
	}

	/** Always 202, whether the e-mail has an account or not. */
	@PostMapping("/password-reset")
	ResponseEntity<Void> requestReset(@RequestBody EmailRequest request) {
		mails.requestPasswordReset(request.email());
		return ResponseEntity.status(HttpStatus.ACCEPTED).build();
	}

}
