package ch.clubnesh.audit;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The club's audit log for the club admin (spec club-tenancy, "Protokoll sensibler Aktionen"). */
@RestController
class AuditController {

	private final JdbcClient jdbc;

	AuditController(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	record AuditEntry(UUID id, OffsetDateTime createdAt, UUID userId, String userEmail, String action, String target,
			String details) {
	}

	@GetMapping("/api/audit")
	@PreAuthorize("hasRole('ADMIN')")
	@Transactional(readOnly = true)
	List<AuditEntry> list(@RequestParam(defaultValue = "200") int limit, @RequestParam(required = false) String action) {
		return jdbc.sql("""
				SELECT id, created_at, user_id, user_email, action, target, details::text AS details FROM audit_event
				WHERE (CAST(? AS text) IS NULL OR action = ?) ORDER BY created_at DESC, id LIMIT ?""")
			.params(action, action, Math.clamp(limit, 1, 1000))
			.query(AuditEntry.class)
			.list();
	}

}
