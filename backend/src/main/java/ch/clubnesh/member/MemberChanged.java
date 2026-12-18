package ch.clubnesh.member;

import java.util.UUID;

/** Published inside the saving transaction; household detection listens for address changes (task 4.4). */
public record MemberChanged(UUID memberId, boolean created, boolean addressChanged) {
}
