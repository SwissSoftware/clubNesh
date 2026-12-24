package ch.clubnesh.audit;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

import ch.clubnesh.auth.AuthUser;
import ch.clubnesh.common.PlatformDb;
import ch.clubnesh.common.TenantContext;

/**
 * Writes the audit log (design decision 10). {@link #record} runs in the caller's transaction, so the entry exists
 * exactly when the action was committed.
 */
@Service
public class Audit {

	/** Actions; the app shows them translated. */
	public static final String LOGIN = "LOGIN";
	public static final String CLUB_CREATED = "CLUB_CREATED";
	public static final String USER_INVITED = "USER_INVITED";
	public static final String ROLES_CHANGED = "ROLES_CHANGED";
	public static final String USER_REMOVED = "USER_REMOVED";
	public static final String DATA_EXPORT = "DATA_EXPORT";
	public static final String MEMBER_DELETED = "MEMBER_DELETED";
	public static final String MEMBER_CREATED_IN_GROUP = "MEMBER_CREATED_IN_GROUP";
	public static final String INVOICE_RUN = "INVOICE_RUN";
	public static final String INVOICE_CANCELLED = "INVOICE_CANCELLED";
	public static final String PAYMENT_IMPORT = "PAYMENT_IMPORT";
	public static final String PAYMENT_IMPORT_UNDONE = "PAYMENT_IMPORT_UNDONE";
	public static final String PAYMENT_MANUAL = "PAYMENT_MANUAL";
	public static final String PAYMENT_SETTLED = "PAYMENT_SETTLED";
	public static final String REMINDERS_SENT = "REMINDERS_SENT";
	public static final String MEMBER_IMPORT = "MEMBER_IMPORT";
	public static final String INVOICE_IMPORT = "INVOICE_IMPORT";
	public static final String INVOICE_IMPORT_UNDONE = "INVOICE_IMPORT_UNDONE";
	public static final String EVENT_PUBLISHED = "EVENT_PUBLISHED";
	public static final String EVENT_CLOSED = "EVENT_CLOSED";
	public static final String EVENT_CANCELLED = "EVENT_CANCELLED";
	public static final String EVENT_STATUS_CHANGED = "EVENT_STATUS_CHANGED";
	public static final String EVENT_DELETED = "EVENT_DELETED";
	public static final String EVENT_LINK_RENEWED = "EVENT_LINK_RENEWED";
	public static final String EVENT_SHIFT_DELETED = "EVENT_SHIFT_DELETED";
	public static final String EVENT_SIGNUP_ADDED = "EVENT_SIGNUP_ADDED";
	public static final String EVENT_SIGNUP_REMOVED = "EVENT_SIGNUP_REMOVED";

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final JdbcClient jdbc;
	private final PlatformDb platform;
	private final Clock clock;

	Audit(JdbcClient jdbc, PlatformDb platform, Clock clock) {
		this.jdbc = jdbc;
		this.platform = platform;
		this.clock = clock;
	}

	/** Entry for the current club and user, in the running club transaction. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void record(String action, String target, Map<String, ?> details) {
		var user = currentUser();
		insert(jdbc, TenantContext.require(), user == null ? null : user.userId(), user == null ? null : user.email(),
				action, target, details);
	}

	/** Entry written by a platform action (no club context), e.g. a login or a new club. */
	public void recordPlatform(UUID clubId, UUID userId, String email, String action, String target,
			Map<String, ?> details) {
		insert(platform.jdbc(), clubId, userId, email, action, target, details);
	}

	private void insert(JdbcClient db, UUID clubId, UUID userId, String email, String action, String target,
			Map<String, ?> details) {
		db.sql("""
				INSERT INTO audit_event (club_id, user_id, user_email, action, target, details, created_at)
				VALUES (?, ?, ?, ?, ?, ?::jsonb, ?)""")
			.params(clubId, userId, email, action, target, JSON.writeValueAsString(details == null ? Map.of() : details),
					OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC))
			.update();
	}

	private static AuthUser currentUser() {
		var auth = SecurityContextHolder.getContext().getAuthentication();
		return auth != null && auth.getPrincipal() instanceof AuthUser user ? user : null;
	}

}
