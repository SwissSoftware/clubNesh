package ch.clubnesh.group;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.auth.AuthUser;
import ch.clubnesh.auth.CurrentUser;
import ch.clubnesh.auth.Role;
import ch.clubnesh.common.ApiException;

/**
 * The group check for trainers (design decision 4): every group, training and attendance endpoint calls it. The admin
 * may do everything; a trainer only in groups he is assigned to.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class GroupAccess {

	private final JdbcClient jdbc;

	GroupAccess(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** 404 for an unknown group (also of another club), 403 if the user is neither admin nor trainer of it. */
	public void requireTrainerOf(UUID groupId) {
		if (jdbc.sql("SELECT count(*) FROM training_group WHERE id = ?").param(groupId).query(Long.class).single() == 0) {
			throw ApiException.notFound("group");
		}
		AuthUser user = CurrentUser.get();
		if (user.has(Role.ADMIN)) {
			return;
		}
		if (!user.has(Role.TRAINER) || !isTrainerOf(groupId, user.userId())) {
			throw ApiException.forbidden();
		}
	}

	/** As {@link #requireTrainerOf} for the group of a training. Returns the group. */
	public UUID requireTrainerOfTraining(UUID trainingId) {
		UUID group = jdbc.sql("SELECT group_id FROM training WHERE id = ?").param(trainingId).query(UUID.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("training"));
		requireTrainerOf(group);
		return group;
	}

	public boolean isAdmin() {
		return CurrentUser.get().has(Role.ADMIN);
	}

	boolean isTrainerOf(UUID groupId, UUID userId) {
		return jdbc.sql("SELECT count(*) FROM group_trainer WHERE group_id = ? AND user_id = ?").params(groupId, userId)
			.query(Long.class).single() > 0;
	}

}
