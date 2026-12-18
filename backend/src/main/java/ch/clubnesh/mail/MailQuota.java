package ch.clubnesh.mail;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import ch.clubnesh.common.PlatformDb;

/**
 * Quota of the mail provider for the whole instance (change mail-quota-aware-queue, design decisions 1, 2, 5 and 6):
 * counts the mails sent in the current day and month, knows until when the provider blocked sending, and forecasts
 * on which day waiting mails go out. Mails of priority 1 (invoices, reminders) may not use the priority reserve.
 */
@Service
public class MailQuota {

	/** Priority of invitations, password resets and data export links. */
	public static final int PRIORITY_HIGH = 0;

	/** Priority of invoices and reminders. */
	public static final int PRIORITY_BULK = 1;

	/** Limits; 0 means unlimited. */
	public record Limits(int daily, int monthly, int ratePerSecond, int priorityReserve, ZoneId zone,
			Duration maxAge) {

		public static final Limits NONE = new Limits(0, 0, 0, 0, ZoneOffset.UTC, Duration.ofDays(7));

		boolean quota() {
			return daily > 0 || monthly > 0;
		}

	}

	/** Forecast for {@code count} new bulk mails: how many go out today and the day of the last one. */
	public record Forecast(boolean limited, int today, LocalDate lastDay) {
	}

	/** Never forecast further than this (a misconfiguration such as a reserve as big as the daily limit). */
	private static final int MAX_DAYS = 400;

	private final PlatformDb platform;
	private final Clock clock;
	private final Limits configured;
	private volatile Limits limits;
	private volatile Instant blockedUntil;

	MailQuota(PlatformDb platform, Clock clock, @Value("${clubnesh.mail.daily-limit:0}") int daily,
			@Value("${clubnesh.mail.monthly-limit:0}") int monthly,
			@Value("${clubnesh.mail.rate-per-second:0}") int ratePerSecond,
			@Value("${clubnesh.mail.priority-reserve:0}") int priorityReserve,
			@Value("${clubnesh.mail.quota-zone:UTC}") ZoneId zone,
			@Value("${clubnesh.mail.max-age:7d}") Duration maxAge) {
		this.platform = platform;
		this.clock = clock;
		this.configured = new Limits(Math.max(0, daily), Math.max(0, monthly), Math.max(0, ratePerSecond),
				Math.max(0, priorityReserve), zone, maxAge);
		this.limits = configured;
	}

	public Limits limits() {
		return limits;
	}

	/** Replaces the limits until {@link #reset()}; for tests. */
	public void configure(Limits limits) {
		this.limits = limits;
	}

	/** Back to the configured limits, no block. */
	public void reset() {
		this.limits = configured;
		this.blockedUntil = null;
	}

	// ---------------------------------------------------------------- provider blocks

	/** The provider refused because of its daily or monthly quota: send nothing until the next day. */
	void blockUntilNextDay() {
		blockedUntil = startOfDay(today().plusDays(1));
	}

	/** The provider refused because of its rate limit or is busy: pause briefly. */
	void blockFor(Duration duration) {
		Instant until = clock.instant().plus(duration);
		if (blockedUntil == null || until.isAfter(blockedUntil)) {
			blockedUntil = until;
		}
	}

	boolean blocked() {
		Instant until = blockedUntil;
		return until != null && clock.instant().isBefore(until);
	}

	// ---------------------------------------------------------------- remaining quota

	/** Mails that may still be sent now: {@code [all, bulk]}; bulk mails may not use the priority reserve. */
	int[] remaining() {
		if (blocked()) {
			return new int[] { 0, 0 };
		}
		Limits l = limits;
		if (!l.quota()) {
			return new int[] { Integer.MAX_VALUE, Integer.MAX_VALUE };
		}
		LocalDate today = today();
		int all = Integer.MAX_VALUE;
		int bulk = Integer.MAX_VALUE;
		if (l.daily() > 0) {
			int used = sentSince(startOfDay(today));
			all = Math.max(0, l.daily() - used);
			bulk = Math.max(0, l.daily() - l.priorityReserve() - used);
		}
		if (l.monthly() > 0) {
			int left = Math.max(0, l.monthly() - sentSince(startOfDay(today.withDayOfMonth(1))));
			all = Math.min(all, left);
			bulk = Math.min(bulk, left);
		}
		return new int[] { all, bulk };
	}

	private int sentSince(Instant start) {
		return platform.jdbc()
			.sql("SELECT count(*) FROM mail_outbox WHERE status = 'SENT' AND sent_at >= ?")
			.param(OffsetDateTime.ofInstant(start, ZoneOffset.UTC))
			.query(Integer.class)
			.single();
	}

	// ---------------------------------------------------------------- forecast

	/** Forecast for {@code count} new bulk mails queued behind the bulk mails already waiting. */
	public Forecast forecast(int count) {
		LocalDate today = today();
		int n = Math.max(0, count);
		if (!limits.quota() && !blocked()) {
			return new Forecast(false, n, today);
		}
		int ahead = waitingBulk();
		List<Integer> cumulative = schedule(ahead + n);
		int sentToday = Math.max(0, Math.min(n, cumulative.getFirst() - ahead));
		LocalDate last = n == 0 ? today : dayOf(cumulative, ahead + n - 1, today);
		return new Forecast(sentToday < n, sentToday, last);
	}

	/**
	 * Expected send day of the waiting bulk mails of {@code kind} for the given references, only those expected after
	 * today. Empty without quota.
	 */
	public Map<UUID, LocalDate> expectedDates(String kind, Collection<UUID> refIds) {
		if (refIds.isEmpty() || (!limits.quota() && !blocked())) {
			return Map.of();
		}
		record Position(UUID refId, int pos) {
		}
		List<Position> positions = platform.jdbc().sql("""
				SELECT ref_id, min(pos) AS pos FROM (
				    SELECT ref_id, kind, (row_number() OVER (ORDER BY created_at, id) - 1)::int AS pos
				    FROM mail_outbox WHERE status = 'PENDING' AND priority = ?) q
				WHERE kind = ? AND ref_id = ANY(?) GROUP BY ref_id""")
			.params(PRIORITY_BULK, kind, refIds.toArray(UUID[]::new))
			.query(Position.class)
			.list();
		if (positions.isEmpty()) {
			return Map.of();
		}
		int max = positions.stream().mapToInt(Position::pos).max().orElse(0);
		List<Integer> cumulative = schedule(max + 1);
		LocalDate today = today();
		var result = new HashMap<UUID, LocalDate>();
		for (Position p : positions) {
			LocalDate day = dayOf(cumulative, p.pos(), today);
			if (day.isAfter(today)) {
				result.put(p.refId(), day);
			}
		}
		return result;
	}

	private int waitingBulk() {
		return platform.jdbc()
			.sql("SELECT count(*) FROM mail_outbox WHERE status = 'PENDING' AND priority = ?")
			.param(PRIORITY_BULK)
			.query(Integer.class)
			.single();
	}

	/**
	 * Cumulative number of bulk mails that can be sent by the end of each day, starting today, until {@code total} is
	 * reached (or {@link #MAX_DAYS}).
	 */
	private List<Integer> schedule(int total) {
		Limits l = limits;
		LocalDate today = today();
		int[] now = remaining();
		int monthLeft = Integer.MAX_VALUE;
		if (l.monthly() > 0) {
			// Without a block, remaining() already contains the monthly quota; count it for later days of this month.
			monthLeft = Math.max(0, l.monthly() - sentSince(startOfDay(today.withDayOfMonth(1))));
		}
		int perDay = l.daily() > 0 ? Math.max(0, l.daily() - l.priorityReserve()) : Integer.MAX_VALUE;
		var cumulative = new ArrayList<Integer>();
		long sum = 0;
		LocalDate day = today;
		for (int i = 0; i < MAX_DAYS && (cumulative.isEmpty() || sum < total); i++) {
			if (i > 0) {
				day = day.plusDays(1);
				if (day.getDayOfMonth() == 1) {
					monthLeft = l.monthly() > 0 ? l.monthly() : Integer.MAX_VALUE;
				}
			}
			int cap = i == 0 ? now[1] : perDay;
			if (i > 0 && blockedUntil != null && startOfDay(day.plusDays(1)).isBefore(blockedUntil.plusNanos(1))) {
				cap = 0;
			}
			cap = Math.min(cap, monthLeft);
			if (monthLeft != Integer.MAX_VALUE) {
				monthLeft -= cap;
			}
			sum = Math.min((long) Integer.MAX_VALUE, sum + cap);
			cumulative.add((int) sum);
		}
		return cumulative;
	}

	/** Day on which the mail at 0-based {@code position} goes out; the last forecast day if beyond. */
	private static LocalDate dayOf(List<Integer> cumulative, int position, LocalDate today) {
		for (int i = 0; i < cumulative.size(); i++) {
			if (position < cumulative.get(i)) {
				return today.plusDays(i);
			}
		}
		return today.plusDays(cumulative.size() - 1L);
	}

	// ---------------------------------------------------------------- time

	LocalDate today() {
		return LocalDate.ofInstant(clock.instant(), limits.zone());
	}

	private Instant startOfDay(LocalDate day) {
		return day.atStartOfDay(limits.zone()).toInstant();
	}

}
