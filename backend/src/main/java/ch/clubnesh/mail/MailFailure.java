package ch.clubnesh.mail;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.mail.MailSendException;

import jakarta.mail.MessagingException;

/**
 * Classifies a failed send (change mail-quota-aware-queue, design decision 3). Only {@link #PERMANENT} failures
 * use up one of the attempts.
 */
enum MailFailure {

	/** The provider's daily or monthly quota is used up: nothing goes out until the next day. */
	DAILY_LIMIT,
	/** Rate limit or the server is busy: pause briefly, then continue. */
	RATE_LIMIT,
	/** Connection problem or another temporary (4xx) answer: try this mail again later. */
	TRANSIENT,
	/** E.g. rejected recipient: counts as a failed attempt. */
	PERMANENT;

	private static final Pattern CODE = Pattern.compile("^\\s*([245]\\d\\d)\\b");

	private static final Set<Integer> BUSY_CODES = Set.of(421, 450, 451, 452);

	private static final List<String> DAY_WORDS = List.of("daily", "monthly", "per day", "sending quota", "account quota");

	private static final List<String> RATE_WORDS = List.of("rate", "too many", "sending limit");

	static MailFailure of(Exception e) {
		List<Throwable> chain = chain(e);
		String text = String.join(" ", chain.stream().map(t -> String.valueOf(t.getMessage())).toList())
			.toLowerCase(Locale.ROOT);
		Integer code = null;
		for (Throwable t : chain) {
			code = returnCode(t);
			if (code != null) {
				break;
			}
		}
		boolean dayText = DAY_WORDS.stream().anyMatch(text::contains);
		boolean limitText = dayText || RATE_WORDS.stream().anyMatch(text::contains);
		if (code != null && (code >= 500 || BUSY_CODES.contains(code)) && limitText) {
			return dayText ? DAILY_LIMIT : RATE_LIMIT;
		}
		if (code != null && BUSY_CODES.contains(code)) {
			return RATE_LIMIT;
		}
		if (code != null && code >= 400 && code < 500) {
			return TRANSIENT;
		}
		if (code == null && chain.stream()
			.anyMatch(t -> t instanceof ConnectException || t instanceof SocketTimeoutException
					|| t instanceof UnknownHostException
					|| t.getClass().getSimpleName().equals("MailConnectException"))) {
			return TRANSIENT;
		}
		if (code == null && text.contains("connection failed")) {
			return TRANSIENT;
		}
		return PERMANENT;
	}

	/** SMTP return code from Jakarta Mail's SMTP exceptions ({@code getReturnCode()}) or the start of the message. */
	private static Integer returnCode(Throwable t) {
		try {
			Object code = t.getClass().getMethod("getReturnCode").invoke(t);
			if (code instanceof Integer i && i >= 200) {
				return i;
			}
		}
		catch (ReflectiveOperationException | RuntimeException ignored) {
			// not an SMTP exception
		}
		if (t.getMessage() != null) {
			Matcher m = CODE.matcher(t.getMessage());
			if (m.find()) {
				return Integer.parseInt(m.group(1));
			}
		}
		return null;
	}

	/** The exception, its causes, Spring's failed message exceptions and Jakarta Mail's next exceptions. */
	private static List<Throwable> chain(Throwable root) {
		var seen = new IdentityHashMap<Throwable, Boolean>();
		var result = new ArrayList<Throwable>();
		Deque<Throwable> todo = new ArrayDeque<>();
		todo.add(root);
		while (!todo.isEmpty()) {
			Throwable t = todo.poll();
			if (t == null || seen.put(t, Boolean.TRUE) != null) {
				continue;
			}
			result.add(t);
			if (t.getCause() != null) {
				todo.add(t.getCause());
			}
			if (t instanceof MessagingException me && me.getNextException() != null) {
				todo.add(me.getNextException());
			}
			if (t instanceof MailSendException mse) {
				for (Map.Entry<Object, Exception> entry : mse.getFailedMessages().entrySet()) {
					todo.add(entry.getValue());
				}
			}
		}
		return result;
	}

}
