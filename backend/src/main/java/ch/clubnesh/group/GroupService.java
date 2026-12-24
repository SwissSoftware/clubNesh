package ch.clubnesh.group;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.annotation.JsonInclude;

import ch.clubnesh.audit.Audit;
import ch.clubnesh.auth.CurrentUser;
import ch.clubnesh.auth.Role;
import ch.clubnesh.auth.UserManagementService;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.group.MemberForTrainer.GuardianContact;
import ch.clubnesh.member.MemberData;
import ch.clubnesh.member.MemberService;
import ch.clubnesh.member.MemberService.SamePerson;

/** Groups, functions, memberships and trainers (spec training-groups). */
@Service
@Transactional
public class GroupService {

	public static final String TRAINING = "TRAINING";
	public static final String ORGANIZATION = "ORGANIZATION";

	public record Trainer(UUID userId, String email, String displayName) {
	}

	public record Group(UUID id, String name, String type, String description, String season, String location,
			OffsetDateTime archivedAt, List<Trainer> trainers, int memberCount, List<String> leaders) {
	}

	/** Leaders are shown apart and are not participants of the attendance list. */
	public record GroupDetail(Group group, List<MemberForTrainer> leaders, List<MemberForTrainer> participants) {
	}

	public record GroupInput(String name, String type, String description, String season, String location) {
	}

	public record Function(UUID id, String name, boolean leader, int usage) {
	}

	/**
	 * Why a new member may be a duplicate: {@code ASSIGNABLE} (with {@code memberId}), {@code IN_GROUP}, {@code LEFT},
	 * or {@code NAME_ONLY} without any data of the existing member.
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Duplicate(String state, UUID memberId, String displayName, Long number) {
	}

	private final JdbcClient jdbc;
	private final GroupAccess access;
	private final MemberService members;
	private final UserManagementService users;
	private final Audit audit;
	private final Clock clock;

	GroupService(JdbcClient jdbc, GroupAccess access, MemberService members, UserManagementService users, Audit audit,
			Clock clock) {
		this.jdbc = jdbc;
		this.access = access;
		this.members = members;
		this.users = users;
		this.audit = audit;
		this.clock = clock;
	}

	// ---------------------------------------------------------------- groups

	/** Admin and treasurer see all groups, a trainer only his own. */
	@Transactional(readOnly = true)
	public List<Group> list(boolean includeArchived) {
		var user = CurrentUser.get();
		boolean all = user.has(Role.ADMIN) || user.has(Role.TREASURER);
		String sql = "SELECT id FROM training_group g WHERE (? OR g.archived_at IS NULL)"
				+ (all ? "" : " AND EXISTS (SELECT 1 FROM group_trainer t WHERE t.group_id = g.id AND t.user_id = ?)")
				+ " ORDER BY lower(name)";
		var q = jdbc.sql(sql).param(includeArchived);
		if (!all) {
			q = q.param(user.userId());
		}
		return q.query(UUID.class).list().stream().map(this::group).toList();
	}

	@Transactional(readOnly = true)
	public GroupDetail get(UUID id, LocalDate at) {
		access.requireTrainerOf(id);
		LocalDate date = at == null ? today() : at;
		var leaders = new ArrayList<MemberForTrainer>();
		var participants = new ArrayList<MemberForTrainer>();
		for (MemberForTrainer m : membersAt(id, date)) {
			(m.leader() ? leaders : participants).add(m);
		}
		return new GroupDetail(group(id), leaders, participants);
	}

	/** Members of the group at {@code date}, leaders included. */
	@Transactional(readOnly = true)
	public List<MemberForTrainer> membersAt(UUID groupId, LocalDate date) {
		record Row(UUID membershipId, UUID memberId, UUID functionId, String function, boolean leader,
				LocalDate validFrom, LocalDate validTo) {
		}
		var rows = jdbc.sql("""
				SELECT gm.id AS membership_id, gm.member_id, gm.function_id, f.name AS function,
				       coalesce(f.is_leader, false) AS leader, gm.valid_from, gm.valid_to
				FROM group_membership gm JOIN member m ON m.id = gm.member_id
				LEFT JOIN group_function f ON f.id = gm.function_id
				WHERE gm.group_id = ? AND gm.valid_from <= ? AND (gm.valid_to IS NULL OR gm.valid_to >= ?)
				ORDER BY lower(coalesce(nullif(m.last_name, ''), m.company)), lower(m.first_name), m.number""")
			.params(groupId, date, date)
			.query(Row.class)
			.list();
		return rows.stream().map(r -> {
			MemberData m = members.get(r.memberId());
			return new MemberForTrainer(r.membershipId(), m.id(), m.number(), m.displayName(), m.firstName(),
					m.lastName(), m.birthDate() == null ? null : m.birthDate().getYear(), m.phonePrivate(),
					m.phoneMobile(), m.email(),
					m.guardians().stream()
						.map(g -> new GuardianContact(g.relation(), g.name(), g.phone(), g.email()))
						.toList(),
					m.remarks(), m.customFields(), r.functionId(), r.function(), r.leader(), r.validFrom(),
					r.validTo());
		}).toList();
	}

	public Group create(GroupInput input) {
		validate(input);
		try {
			UUID id = jdbc.sql("""
					INSERT INTO training_group (club_id, name, type, description, season, location)
					VALUES (?, ?, ?, ?, ?, ?) RETURNING id""")
				.params(TenantContext.require(), input.name().trim(), type(input), blank(input.description()),
						blank(input.season()), blank(input.location()))
				.query(UUID.class)
				.single();
			return group(id);
		}
		catch (DuplicateKeyException e) {
			throw ApiException.validation("name", "error.group.nameTaken");
		}
	}

	public Group update(UUID id, GroupInput input) {
		requireGroup(id);
		validate(input);
		if (ORGANIZATION.equals(type(input)) && hasSchedule(id)) {
			throw ApiException.validation("type", "error.group.hasTrainings");
		}
		try {
			jdbc.sql("""
					UPDATE training_group SET name = ?, type = ?, description = ?, season = ?, location = ? WHERE id = ?""")
				.params(input.name().trim(), type(input), blank(input.description()), blank(input.season()),
						blank(input.location()), id)
				.update();
		}
		catch (DuplicateKeyException e) {
			throw ApiException.validation("name", "error.group.nameTaken");
		}
		return group(id);
	}

	/** Archived groups keep their attendance but get no new trainings and are hidden from the lists. */
	public Group archive(UUID id, boolean archived) {
		requireGroup(id);
		jdbc.sql("UPDATE training_group SET archived_at = CASE WHEN ? THEN coalesce(archived_at, now()) END WHERE id = ?")
			.params(archived, id)
			.update();
		return group(id);
	}

	/** Group row as {@link Group}; requires that it exists. */
	public Group group(UUID id) {
		record Row(UUID id, String name, String type, String description, String season, String location,
				OffsetDateTime archivedAt) {
		}
		Row g = jdbc.sql("SELECT id, name, type, description, season, location, archived_at FROM training_group WHERE id = ?")
			.param(id)
			.query(Row.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("group"));
		LocalDate today = today();
		var trainers = jdbc.sql("""
				SELECT u.id AS user_id, u.email, u.display_name FROM group_trainer t JOIN app_user u ON u.id = t.user_id
				WHERE t.group_id = ? ORDER BY lower(coalesce(u.display_name, u.email))""")
			.param(id)
			.query(Trainer.class)
			.list();
		int count = jdbc.sql("""
				SELECT count(DISTINCT member_id) FROM group_membership
				WHERE group_id = ? AND valid_from <= ? AND (valid_to IS NULL OR valid_to >= ?)""")
			.params(id, today, today)
			.query(Integer.class)
			.single();
		var leaders = jdbc.sql("""
				SELECT trim(coalesce(m.first_name, '') || ' ' || coalesce(m.last_name, ''))
				FROM group_membership gm JOIN member m ON m.id = gm.member_id JOIN group_function f ON f.id = gm.function_id
				WHERE gm.group_id = ? AND f.is_leader AND gm.valid_from <= ? AND (gm.valid_to IS NULL OR gm.valid_to >= ?)
				ORDER BY 1""")
			.params(id, today, today)
			.query(String.class)
			.list();
		return new Group(g.id(), g.name(), g.type(), g.description(), g.season(), g.location(), g.archivedAt(),
				trainers, count, leaders);
	}

	private void validate(GroupInput input) {
		var error = ApiException.validation();
		if (input.name() == null || input.name().isBlank()) {
			error.field("name", "error.group.name");
		}
		if (input.type() != null && !input.type().isBlank() && !Set.of(TRAINING, ORGANIZATION).contains(input.type())) {
			error.field("type", "error.group.type");
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
	}

	private static String type(GroupInput input) {
		return input.type() == null || input.type().isBlank() ? TRAINING : input.type();
	}

	private boolean hasSchedule(UUID id) {
		return jdbc.sql("""
				SELECT (SELECT count(*) FROM training_series WHERE group_id = ?) + (SELECT count(*) FROM training WHERE group_id = ?)""")
			.params(id, id)
			.query(Long.class)
			.single() > 0;
	}

	// ---------------------------------------------------------------- functions

	@Transactional(readOnly = true)
	public List<Function> functions() {
		return jdbc.sql("""
				SELECT f.id, f.name, f.is_leader AS leader, (SELECT count(*) FROM group_membership m WHERE m.function_id = f.id) AS usage
				FROM group_function f ORDER BY lower(f.name)""")
			.query(Function.class)
			.list();
	}

	public Function createFunction(String name, boolean leader) {
		if (name == null || name.isBlank()) {
			throw ApiException.validation("name", "error.function.name");
		}
		try {
			UUID id = jdbc.sql("INSERT INTO group_function (club_id, name, is_leader) VALUES (?, ?, ?) RETURNING id")
				.params(TenantContext.require(), name.trim(), leader)
				.query(UUID.class)
				.single();
			return function(id);
		}
		catch (DuplicateKeyException e) {
			throw ApiException.validation("name", "error.function.nameTaken");
		}
	}

	public Function updateFunction(UUID id, String name, boolean leader) {
		function(id);
		if (name == null || name.isBlank()) {
			throw ApiException.validation("name", "error.function.name");
		}
		try {
			jdbc.sql("UPDATE group_function SET name = ?, is_leader = ? WHERE id = ?").params(name.trim(), leader, id)
				.update();
		}
		catch (DuplicateKeyException e) {
			throw ApiException.validation("name", "error.function.nameTaken");
		}
		if (leader) {
			// Linked users of members who lead with this function become trainers of those groups.
			jdbc.sql("SELECT DISTINCT member_id FROM group_membership WHERE function_id = ?").param(id).query(UUID.class)
				.list()
				.forEach(this::assignLeaderGroups);
		}
		return function(id);
	}

	public void deleteFunction(UUID id) {
		if (function(id).usage() > 0) {
			throw ApiException.conflict("error.function.inUse");
		}
		jdbc.sql("DELETE FROM group_function WHERE id = ?").param(id).update();
	}

	private Function function(UUID id) {
		return functions().stream().filter(f -> f.id().equals(id)).findFirst()
			.orElseThrow(() -> ApiException.notFound("function"));
	}

	// ---------------------------------------------------------------- memberships

	/** Adds an active or passive member, from {@code validFrom} (default today). Admin and the group's trainers. */
	public MemberForTrainer addMember(UUID groupId, UUID memberId, UUID functionId, LocalDate validFrom) {
		access.requireTrainerOf(groupId);
		requireActiveGroup(groupId);
		LocalDate from = validFrom == null ? today() : validFrom;
		String status = jdbc.sql("SELECT status FROM member WHERE id = ? AND anonymized_at IS NULL").param(memberId)
			.query(String.class)
			.optional()
			.orElseThrow(() -> ApiException.validation("memberId", "error.member.unknown"));
		if ("LEFT".equals(status)) {
			throw ApiException.validation("memberId", "error.group.memberLeft");
		}
		requireFunction(functionId);
		if (isMemberFrom(groupId, memberId, from)) {
			throw ApiException.conflict("error.group.alreadyMember");
		}
		UUID id = jdbc.sql("""
				INSERT INTO group_membership (club_id, group_id, member_id, function_id, valid_from)
				VALUES (?, ?, ?, ?, ?) RETURNING id""")
			.params(TenantContext.require(), groupId, memberId, functionId, from)
			.query(UUID.class)
			.single();
		assignLeaderGroups(memberId);
		return membership(groupId, id);
	}

	/**
	 * Creates an active member and adds him to the group in one transaction (spec "Neues Mitglied in der Gruppe
	 * erfassen"). Admin and the group's trainers. Unless {@code allowDuplicate} is set, a member who may be the same
	 * person is reported as conflict and nothing is saved.
	 */
	public MemberForTrainer createMember(UUID groupId, NewGroupMember input) {
		access.requireTrainerOf(groupId);
		requireActiveGroup(groupId);
		var error = ApiException.validation();
		if (blank(input.firstName()) == null) {
			error.field("firstName", "error.group.memberFirstName");
		}
		if (blank(input.lastName()) == null) {
			error.field("lastName", "error.group.memberLastName");
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
		LocalDate from = input.validFrom() == null ? today() : input.validFrom();
		if (!input.allowDuplicate()) {
			members.findSamePerson(input.firstName(), input.lastName(), input.birthDate()).ifPresent(p -> {
				throw ApiException.conflict("error.group.duplicateMember")
					.with("duplicate", duplicate(groupId, p, input.birthDate(), from));
			});
		}
		MemberData member = members.create(input.toMember(from));
		MemberForTrainer added = addMember(groupId, member.id(), input.functionId(), from);
		audit.record(Audit.MEMBER_CREATED_IN_GROUP, "Mitglied " + member.number(),
				Map.of("group", group(groupId).name()));
		return added;
	}

	/** A trainer learns nothing about the existing member unless he knows both the name and the birth date. */
	private Duplicate duplicate(UUID groupId, SamePerson person, LocalDate birthDate, LocalDate from) {
		boolean sameBirthDate = birthDate != null && birthDate.equals(person.birthDate());
		if (!access.isAdmin() && !sameBirthDate) {
			return new Duplicate("NAME_ONLY", null, null, null);
		}
		if (isMemberFrom(groupId, person.id(), from)) {
			return new Duplicate("IN_GROUP", null, person.displayName(), person.number());
		}
		if ("LEFT".equals(person.status())) {
			return new Duplicate("LEFT", null, person.displayName(), person.number());
		}
		return new Duplicate("ASSIGNABLE", person.id(), person.displayName(), person.number());
	}

	/** Whether the member is in the group at {@code from} or later. */
	private boolean isMemberFrom(UUID groupId, UUID memberId, LocalDate from) {
		return jdbc.sql("""
				SELECT count(*) FROM group_membership WHERE group_id = ? AND member_id = ?
				AND (valid_to IS NULL OR valid_to >= ?)""")
			.params(groupId, memberId, from)
			.query(Long.class)
			.single() > 0;
	}

	/** Sets or removes the function of a membership. */
	public MemberForTrainer setFunction(UUID groupId, UUID membershipId, UUID functionId) {
		access.requireTrainerOf(groupId);
		requireFunction(functionId);
		UUID memberId = membershipMember(groupId, membershipId);
		jdbc.sql("UPDATE group_membership SET function_id = ? WHERE id = ?").params(functionId, membershipId).update();
		assignLeaderGroups(memberId);
		return membership(groupId, membershipId);
	}

	/**
	 * Ends a membership: the member is in the group up to the day before {@code date} (default today) and keeps his
	 * attendance of earlier trainings. A membership that had not started yet is removed.
	 */
	public void removeMember(UUID groupId, UUID membershipId, LocalDate date) {
		access.requireTrainerOf(groupId);
		membershipMember(groupId, membershipId);
		LocalDate end = (date == null ? today() : date).minusDays(1);
		jdbc.sql("DELETE FROM group_membership WHERE id = ? AND valid_from > ?").params(membershipId, end).update();
		jdbc.sql("UPDATE group_membership SET valid_to = ? WHERE id = ? AND (valid_to IS NULL OR valid_to > ?)")
			.params(end, membershipId, end)
			.update();
	}

	private MemberForTrainer membership(UUID groupId, UUID membershipId) {
		LocalDate from = jdbc.sql("SELECT valid_from FROM group_membership WHERE id = ?").param(membershipId)
			.query(LocalDate.class).single();
		return membersAt(groupId, from).stream().filter(m -> m.membershipId().equals(membershipId)).findFirst()
			.orElseThrow();
	}

	private UUID membershipMember(UUID groupId, UUID membershipId) {
		return jdbc.sql("SELECT member_id FROM group_membership WHERE id = ? AND group_id = ?")
			.params(membershipId, groupId)
			.query(UUID.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("membership"));
	}

	private void requireFunction(UUID functionId) {
		if (functionId != null && jdbc.sql("SELECT count(*) FROM group_function WHERE id = ?").param(functionId)
			.query(Long.class).single() == 0) {
			throw ApiException.validation("functionId", "error.function.unknown");
		}
	}

	// ---------------------------------------------------------------- trainers

	public Group addTrainer(UUID groupId, UUID userId) {
		requireGroup(groupId);
		long trainer = jdbc.sql("SELECT count(*) FROM user_club_role WHERE user_id = ? AND role = 'TRAINER'")
			.param(userId).query(Long.class).single();
		if (trainer == 0) {
			throw ApiException.validation("userId", "error.group.notTrainer");
		}
		jdbc.sql("INSERT INTO group_trainer (club_id, group_id, user_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING")
			.params(TenantContext.require(), groupId, userId)
			.update();
		return group(groupId);
	}

	public Group removeTrainer(UUID groupId, UUID userId) {
		requireGroup(groupId);
		jdbc.sql("DELETE FROM group_trainer WHERE group_id = ? AND user_id = ?").params(groupId, userId).update();
		return group(groupId);
	}

	/**
	 * Invites a member with a leader function as trainer: the user is linked to the member and becomes trainer of all
	 * groups the member leads (spec "Leiter als Trainer einladen").
	 */
	public List<Group> inviteLeader(UUID memberId, String email) {
		MemberData member = members.get(memberId);
		LocalDate today = today();
		if (leaderGroups(memberId, today).isEmpty()) {
			throw ApiException.validation("memberId", "error.group.notLeader");
		}
		String address = email == null || email.isBlank() ? member.email() : email.trim();
		if (address == null || address.isBlank()) {
			throw ApiException.validation("email", "error.users.email");
		}
		var user = users.invite(address, member.firstName() == null ? member.displayName()
				: (member.firstName() + " " + (member.lastName() == null ? "" : member.lastName())).trim(),
				Set.of(Role.TRAINER));
		try {
			jdbc.sql("UPDATE member SET user_id = ? WHERE id = ?").params(user.id(), memberId).update();
		}
		catch (DuplicateKeyException e) {
			throw ApiException.conflict("error.group.userLinked");
		}
		assignLeaderGroups(memberId);
		return leaderGroups(memberId, today).stream().map(this::group).toList();
	}

	/** Makes the member's linked user trainer of every group the member currently leads. */
	void assignLeaderGroups(UUID memberId) {
		UUID userId = jdbc.sql("SELECT user_id FROM member WHERE id = ?").param(memberId).query(UUID.class).optional()
			.orElse(null);
		if (userId == null) {
			return;
		}
		boolean trainer = jdbc.sql("SELECT count(*) FROM user_club_role WHERE user_id = ? AND role = 'TRAINER'")
			.param(userId).query(Long.class).single() > 0;
		if (!trainer) {
			return;
		}
		for (UUID group : leaderGroups(memberId, today())) {
			jdbc.sql("INSERT INTO group_trainer (club_id, group_id, user_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING")
				.params(TenantContext.require(), group, userId)
				.update();
		}
	}

	private List<UUID> leaderGroups(UUID memberId, LocalDate at) {
		return jdbc.sql("""
				SELECT DISTINCT gm.group_id FROM group_membership gm JOIN group_function f ON f.id = gm.function_id
				WHERE gm.member_id = ? AND f.is_leader AND (gm.valid_to IS NULL OR gm.valid_to >= ?)""")
			.params(memberId, at)
			.query(UUID.class)
			.list();
	}

	// ---------------------------------------------------------------- helpers

	private void requireGroup(UUID id) {
		if (jdbc.sql("SELECT count(*) FROM training_group WHERE id = ?").param(id).query(Long.class).single() == 0) {
			throw ApiException.notFound("group");
		}
	}

	/** Not archived; used before adding members or trainings. */
	void requireActiveGroup(UUID id) {
		Map<String, Object> g = jdbc.sql("SELECT archived_at, type FROM training_group WHERE id = ?").param(id)
			.query()
			.singleRow();
		if (g.get("archived_at") != null) {
			throw ApiException.conflict("error.group.archived");
		}
	}

	private LocalDate today() {
		return LocalDate.now(clock);
	}

	private static String blank(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}

}
