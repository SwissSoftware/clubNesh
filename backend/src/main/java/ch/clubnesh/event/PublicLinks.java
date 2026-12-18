package ch.clubnesh.event;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.auth.Tokens;
import ch.clubnesh.common.PlatformDb;
import ch.clubnesh.common.TenantContext;

/**
 * Public links of events and helpers (design decision 3): 128-bit random tokens, base64url with 22 characters. The
 * platform table {@code public_event_link} maps their hash to the club, so a request without login can pick the club
 * before it reads under row-level security. Written in the running club transaction through the
 * {@code SECURITY DEFINER} functions; read on the platform connections.
 */
@Component
class PublicLinks {

	enum Kind {
		EVENT, PERSON
	}

	record Link(UUID clubId, UUID targetId) {
	}

	private static final SecureRandom RANDOM = new SecureRandom();

	private final JdbcClient jdbc;
	private final PlatformDb platform;

	PublicLinks(JdbcClient jdbc, PlatformDb platform) {
		this.jdbc = jdbc;
		this.platform = platform;
	}

	static String newToken() {
		byte[] bytes = new byte[16];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	/** Registers {@code token} for {@code target}; a new EVENT link replaces the previous one of that event. */
	@Transactional(propagation = Propagation.MANDATORY)
	void set(Kind kind, String token, UUID target) {
		jdbc.sql("SELECT set_public_event_link(?, ?, ?, ?)")
			.params(Tokens.hash(token), kind.name(), TenantContext.require(), target)
			.query((rs, n) -> 1)
			.list();
	}

	/** Removes the links of events or persons of the current club. */
	@Transactional(propagation = Propagation.MANDATORY)
	void delete(Collection<UUID> targets) {
		if (targets.isEmpty()) {
			return;
		}
		jdbc.sql("SELECT delete_public_event_link(?)")
			.param(targets.toArray(UUID[]::new))
			.query(Integer.class)
			.single();
	}

	/** Club and target of a token, without club context. */
	Optional<Link> resolve(Kind kind, String token) {
		if (token == null || token.length() > 64) {
			return Optional.empty();
		}
		return platform.jdbc()
			.sql("SELECT club_id, target_id FROM public_event_link WHERE token_hash = ? AND kind = ?")
			.params(Tokens.hash(token), kind.name())
			.query(Link.class)
			.optional();
	}

}
