package ch.clubnesh.event;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * At most {@link #LIMIT} public submissions per client IP in {@link #WINDOW} (design decision 5): a sliding window in
 * memory, enough for the single instance. The IP is the remote address, which Tomcat takes from
 * {@code X-Forwarded-For} of the proxy ({@code server.forward-headers-strategy: native}).
 */
@Component
class SignupRateLimiter {

	static final int LIMIT = 10;
	static final Duration WINDOW = Duration.ofMinutes(10);

	private final Map<String, Deque<Instant>> hits = new ConcurrentHashMap<>();
	private final Clock clock;

	SignupRateLimiter(Clock clock) {
		this.clock = clock;
	}

	/** Counts a submission of {@code ip}; false if it is over the limit. */
	boolean tryAcquire(String ip) {
		Instant now = clock.instant();
		var result = new boolean[1];
		hits.compute(ip == null ? "" : ip, (key, times) -> {
			var window = times == null ? new ArrayDeque<Instant>() : times;
			prune(window, now);
			result[0] = window.size() < LIMIT;
			if (result[0]) {
				window.addLast(now);
			}
			return window;
		});
		return result[0];
	}

	private static void prune(Deque<Instant> window, Instant now) {
		while (!window.isEmpty() && !window.peekFirst().isAfter(now.minus(WINDOW))) {
			window.removeFirst();
		}
	}

	/** Drops addresses without recent submissions, so the map does not grow. */
	@Scheduled(fixedDelayString = "PT10M")
	void cleanUp() {
		Instant now = clock.instant();
		hits.keySet().forEach(ip -> hits.computeIfPresent(ip, (key, window) -> {
			prune(window, now);
			return window.isEmpty() ? null : window;
		}));
	}

	/** For tests. */
	void reset() {
		hits.clear();
	}

}
