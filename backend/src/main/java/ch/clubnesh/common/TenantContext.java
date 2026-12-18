package ch.clubnesh.common;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The club the current thread works for (design decision 2). {@link TenantTransactionManager} copies it into the
 * transaction-local database setting {@code app.club_id} when a transaction starts; row-level security then shows only
 * that club's rows. Without a club, queries see no club data.
 * <p>
 * Requests get their club from the {@code X-Club-Id} header after the role check; background jobs use
 * {@link #callAs}.
 */
public final class TenantContext {

	private static final ThreadLocal<UUID> CURRENT = new ThreadLocal<>();

	private TenantContext() {
	}

	public static Optional<UUID> current() {
		return Optional.ofNullable(CURRENT.get());
	}

	/** The current club; fails if there is none, e.g. in code that must never run outside a club. */
	public static UUID require() {
		UUID club = CURRENT.get();
		if (club == null) {
			throw new IllegalStateException("No club in the current context");
		}
		return club;
	}

	/** Runs {@code action} for {@code clubId} and restores the previous club afterwards. */
	public static <T> T callAs(UUID clubId, Supplier<T> action) {
		UUID previous = CURRENT.get();
		if (TransactionSynchronizationManager.isActualTransactionActive() && !java.util.Objects.equals(previous, clubId)) {
			// app.club_id was fixed when the transaction began; switching now would silently keep the old club.
			throw new IllegalStateException("Cannot switch the club inside a running transaction");
		}
		CURRENT.set(clubId);
		try {
			return action.get();
		}
		finally {
			if (previous == null) {
				CURRENT.remove();
			}
			else {
				CURRENT.set(previous);
			}
		}
	}

	public static void runAs(UUID clubId, Runnable action) {
		callAs(clubId, () -> {
			action.run();
			return null;
		});
	}

	/** For the request filter: set at the start of a request, {@link #clear()} at its end. */
	public static void set(UUID clubId) {
		CURRENT.set(clubId);
	}

	public static void clear() {
		CURRENT.remove();
	}

}
