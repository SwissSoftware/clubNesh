package ch.clubnesh.member;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.common.TenantContext;
import ch.clubnesh.member.MemberColumns.GroupRef;

/**
 * Group memberships as written in an import's {@code [Gruppen]}: missing groups and functions are created, the member's
 * current memberships are made equal to the list (new ones from today, removed ones end yesterday).
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class ImportGroups {

	private final JdbcClient jdbc;

	ImportGroups(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Current memberships as "Gruppe (Funktion)", sorted. */
	List<String> current(UUID memberId, LocalDate today) {
		return jdbc.sql("""
				SELECT g.name || coalesce(' (' || f.name || ')', '') FROM group_membership m
				JOIN training_group g ON g.id = m.group_id LEFT JOIN group_function f ON f.id = m.function_id
				WHERE m.member_id = ? AND (m.valid_to IS NULL OR m.valid_to >= ?) ORDER BY 1""")
			.params(memberId, today)
			.query(String.class)
			.list();
	}

	void sync(UUID memberId, List<GroupRef> wanted, LocalDate today) {
		record Current(UUID id, UUID groupId, UUID functionId, LocalDate validFrom) {
		}
		var current = jdbc.sql("""
				SELECT id, group_id, function_id, valid_from FROM group_membership
				WHERE member_id = ? AND (valid_to IS NULL OR valid_to >= ?)""")
			.params(memberId, today)
			.query(Current.class)
			.list();
		var keep = new java.util.HashSet<UUID>();
		for (GroupRef ref : wanted) {
			UUID group = group(ref.group());
			UUID function = ref.function() == null ? null : function(ref.function());
			var existing = current.stream().filter(c -> c.groupId().equals(group) && !keep.contains(c.id())).findFirst();
			if (existing.isPresent()) {
				keep.add(existing.get().id());
				if (!java.util.Objects.equals(existing.get().functionId(), function)) {
					jdbc.sql("UPDATE group_membership SET function_id = ? WHERE id = ?").params(function, existing.get().id())
						.update();
				}
			}
			else {
				jdbc.sql("""
						INSERT INTO group_membership (club_id, group_id, member_id, function_id, valid_from)
						VALUES (?, ?, ?, ?, ?)""")
					.params(TenantContext.require(), group, memberId, function, today)
					.update();
			}
		}
		for (Current c : current) {
			if (keep.contains(c.id())) {
				continue;
			}
			if (!c.validFrom().isBefore(today)) {
				jdbc.sql("DELETE FROM group_membership WHERE id = ?").param(c.id()).update();
			}
			else {
				jdbc.sql("UPDATE group_membership SET valid_to = ? WHERE id = ?").params(today.minusDays(1), c.id()).update();
			}
		}
	}

	private UUID group(String name) {
		return jdbc.sql("SELECT id FROM training_group WHERE lower(name) = lower(?)").param(name).query(UUID.class)
			.optional()
			.orElseGet(() -> jdbc.sql("INSERT INTO training_group (club_id, name) VALUES (?, ?) RETURNING id")
				.params(TenantContext.require(), name)
				.query(UUID.class)
				.single());
	}

	private UUID function(String name) {
		return jdbc.sql("SELECT id FROM group_function WHERE lower(name) = lower(?)").param(name).query(UUID.class)
			.optional()
			.orElseGet(() -> jdbc.sql("INSERT INTO group_function (club_id, name) VALUES (?, ?) RETURNING id")
				.params(TenantContext.require(), name)
				.query(UUID.class)
				.single());
	}

}
