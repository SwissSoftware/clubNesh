package ch.clubnesh.auth;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.audit.Audit;
import ch.clubnesh.club.ClubRepository;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.TenantContext;

/**
 * Users of the current club (spec access-control, "Rollen im Verein"): invite, change and remove roles. The last club
 * admin cannot lose the admin role. Every change is logged.
 */
@Service
@Transactional
public class UserManagementService {

	private final JdbcClient jdbc;
	private final AccountMails accounts;
	private final ClubRepository clubs;
	private final Audit audit;

	UserManagementService(JdbcClient jdbc, AccountMails accounts, ClubRepository clubs, Audit audit) {
		this.jdbc = jdbc;
		this.accounts = accounts;
		this.clubs = clubs;
		this.audit = audit;
	}

	public record ClubUser(UUID id, String email, String displayName, boolean invitationPending, List<Role> roles) {
	}

	@Transactional(readOnly = true)
	public List<ClubUser> list() {
		var rows = jdbc.sql("""
				SELECT u.id, u.email, u.display_name, u.password_hash IS NULL AS pending, r.role
				FROM user_club_role r JOIN app_user u ON u.id = r.user_id
				ORDER BY lower(coalesce(u.display_name, u.email)), u.id, r.role""")
			.query((rs, n) -> new Object[] { rs.getObject("id", UUID.class), rs.getString("email"),
					rs.getString("display_name"), rs.getBoolean("pending"), Role.valueOf(rs.getString("role")) })
			.list();
		Map<UUID, ClubUser> users = new LinkedHashMap<>();
		for (Object[] r : rows) {
			UUID id = (UUID) r[0];
			var roles = new ArrayList<Role>(users.containsKey(id) ? users.get(id).roles() : List.of());
			roles.add((Role) r[4]);
			users.put(id, new ClubUser(id, (String) r[1], (String) r[2], (Boolean) r[3], List.copyOf(roles)));
		}
		return List.copyOf(users.values());
	}

	/** Invites {@code email} with {@code roles}; an existing account only gets the roles and a notice. */
	public ClubUser invite(String email, String displayName, Set<Role> roles) {
		if (email == null || !email.contains("@")) {
			throw ApiException.validation("email", "error.users.email");
		}
		if (roles == null || roles.isEmpty()) {
			throw ApiException.validation("roles", "error.users.noRole");
		}
		UUID userId = accounts.findOrCreateUser(email, displayName);
		for (Role role : roles) {
			jdbc.sql("INSERT INTO user_club_role (club_id, user_id, role) VALUES (?, ?, ?) ON CONFLICT DO NOTHING")
				.params(TenantContext.require(), userId, role.name())
				.update();
		}
		var club = clubs.findCurrent().orElseThrow();
		accounts.invite(userId, club.id(), club.name());
		audit.record(Audit.USER_INVITED, LoginService.normalize(email), Map.of("roles", sorted(roles)));
		return user(userId);
	}

	/** Replaces the roles of a user in this club; an empty set removes the user from the club. */
	public ClubUser setRoles(UUID userId, Set<Role> newRoles) {
		Set<Role> roles = newRoles == null || newRoles.isEmpty() ? EnumSet.noneOf(Role.class) : EnumSet.copyOf(newRoles);
		Set<Role> before = currentRoles(userId);
		if (before.isEmpty()) {
			throw ApiException.notFound("user");
		}
		if (before.contains(Role.ADMIN) && !roles.contains(Role.ADMIN)) {
			// Lock the club row so two admins cannot remove each other at the same time.
			jdbc.sql("SELECT id FROM club FOR UPDATE").query(UUID.class).single();
			long admins = jdbc.sql("SELECT count(*) FROM user_club_role WHERE role = 'ADMIN'").query(Long.class).single();
			if (admins <= 1) {
				throw ApiException.conflict("error.users.lastAdmin");
			}
		}
		jdbc.sql("DELETE FROM user_club_role WHERE user_id = ?").param(userId).update();
		for (Role role : roles) {
			jdbc.sql("INSERT INTO user_club_role (club_id, user_id, role) VALUES (?, ?, ?)")
				.params(TenantContext.require(), userId, role.name())
				.update();
		}
		String email = jdbc.sql("SELECT email FROM app_user WHERE id = ?").param(userId).query(String.class)
			.optional().orElse(userId.toString());
		if (roles.isEmpty()) {
			audit.record(Audit.USER_REMOVED, email, Map.of("before", sorted(before)));
			return null;
		}
		audit.record(Audit.ROLES_CHANGED, email, Map.of("before", sorted(before), "after", sorted(roles)));
		return user(userId);
	}

	private Set<Role> currentRoles(UUID userId) {
		var roles = EnumSet.noneOf(Role.class);
		jdbc.sql("SELECT role FROM user_club_role WHERE user_id = ?")
			.param(userId)
			.query(String.class)
			.list()
			.forEach(r -> roles.add(Role.valueOf(r)));
		return roles;
	}

	private ClubUser user(UUID id) {
		return list().stream().filter(u -> u.id().equals(id)).findFirst().orElseThrow();
	}

	private static List<String> sorted(Set<Role> roles) {
		return roles.stream().sorted().map(Role::name).toList();
	}

}
