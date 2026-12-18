package ch.clubnesh.mail;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import jakarta.mail.MessagingException;

import ch.clubnesh.common.PlatformDb;

/**
 * Mail outbox (design decision 8). {@link #queue} writes in the caller's transaction (club connections) or, for
 * platform mails, on the platform connections; {@link #sendPending} sends a limited batch per run and retries failed
 * mails up to {@link #MAX_ATTEMPTS} times. It keeps the provider's quota and rate ({@link MailQuota}): mails over the
 * quota, refused because of a limit or failing temporarily stay queued without using up an attempt
 * (change mail-quota-aware-queue).
 */
@Service
public class MailOutbox {

	static final int MAX_ATTEMPTS = 3;

	/** Mail kinds that go before invoices and reminders and may use the priority reserve. */
	static final Set<String> HIGH_PRIORITY_KINDS = Set.of("INVITATION", "PASSWORD_RESET", "DATA_EXPORT");

	/** Pause after a temporary failure of one mail. */
	static final Duration TRANSIENT_RETRY = Duration.ofMinutes(5);

	/** Pause of all sending after a rate limit of the provider. */
	static final Duration RATE_LIMIT_PAUSE = Duration.ofMinutes(1);

	/** Waits between two sends; replaceable so tests do not wait. */
	@FunctionalInterface
	public interface Sleeper {

		void sleep(Duration duration) throws InterruptedException;

	}

	private static final Logger log = LoggerFactory.getLogger(MailOutbox.class);

	private final JdbcClient jdbc;
	private final PlatformDb platform;
	private final JavaMailSender sender;
	private final Clock clock;
	private final ObjectProvider<MailStatusListener> listeners;
	private final ObjectProvider<MailAttachments> attachmentProviders;
	private final MailQuota quota;
	private volatile Sleeper sleeper = d -> Thread.sleep(d.toMillis());
	private final String from;
	private final int batchSize;
	private final boolean schedulerEnabled;

	MailOutbox(JdbcClient jdbc, PlatformDb platform, JavaMailSender sender, Clock clock,
			ObjectProvider<MailStatusListener> listeners, ObjectProvider<MailAttachments> attachmentProviders,
			MailQuota quota, @Value("${clubnesh.mail.from}") String from,
			@Value("${clubnesh.mail.batch-size:30}") int batchSize,
			@Value("${clubnesh.mail.scheduler-enabled:true}") boolean schedulerEnabled) {
		this.jdbc = jdbc;
		this.platform = platform;
		this.sender = sender;
		this.clock = clock;
		this.listeners = listeners;
		this.attachmentProviders = attachmentProviders;
		this.quota = quota;
		this.from = from;
		this.batchSize = batchSize;
		this.schedulerEnabled = schedulerEnabled;
	}

	/** Queues a club mail in the running club transaction. */
	@Transactional(propagation = Propagation.MANDATORY)
	public UUID queue(OutgoingMail mail) {
		return insert(jdbc, mail);
	}

	/** Queues a mail on the platform connections (no club, or written by the platform operator). */
	public UUID queuePlatform(OutgoingMail mail) {
		return insert(platform.jdbc(), mail);
	}

	private UUID insert(JdbcClient db, OutgoingMail mail) {
		OffsetDateTime now = now();
		return db.sql("""
				INSERT INTO mail_outbox (club_id, kind, ref_id, recipient, reply_to, subject, body, priority,
				                         next_attempt_at, created_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
			.params(mail.clubId(), mail.kind(), mail.refId(), mail.recipient(), mail.replyTo(), mail.subject(),
					mail.body(), priority(mail.kind()), now, now)
			.query(UUID.class)
			.single();
	}

	static int priority(String kind) {
		return HIGH_PRIORITY_KINDS.contains(kind) ? MailQuota.PRIORITY_HIGH : MailQuota.PRIORITY_BULK;
	}

	/** Replaces the pause between two sends; for tests. */
	public void sleeper(Sleeper sleeper) {
		this.sleeper = sleeper;
	}

	@Scheduled(fixedDelayString = "${clubnesh.mail.interval:10s}")
	void scheduledSend() {
		if (schedulerEnabled) {
			sendPending();
		}
	}

	/**
	 * Fails mails older than the maximum age, then sends up to one batch of due mails within the remaining quota;
	 * returns how many were sent.
	 */
	public int sendPending() {
		record Pending(UUID id, UUID clubId, String kind, UUID refId, String recipient, String replyTo, String subject,
				String body, int priority, int attempts) {
		}
		failExpired();
		int[] remaining = quota.remaining();
		int all = remaining[0];
		int bulk = remaining[1];
		if (all <= 0) {
			return 0;
		}
		List<Pending> due = platform.jdbc().sql("""
				SELECT id, club_id, kind, ref_id, recipient, reply_to, subject, body, priority, attempts FROM mail_outbox
				WHERE status = 'PENDING' AND next_attempt_at <= ? ORDER BY priority, created_at LIMIT ?""")
			.params(now(), Math.min(batchSize, all))
			.query(Pending.class)
			.list();
		int rate = quota.limits().ratePerSecond();
		int sent = 0;
		boolean first = true;
		for (Pending m : due) {
			if (m.priority() != MailQuota.PRIORITY_HIGH && sent >= bulk) {
				break;
			}
			if (!first && rate > 0 && !pause(Duration.ofMillis((1000L + rate - 1) / rate))) {
				break;
			}
			first = false;
			try {
				var attachments = attachmentProviders.orderedStream()
					.flatMap(p -> p.attachments(m.kind(), m.refId(), m.clubId()).stream())
					.toList();
				var message = sender.createMimeMessage();
				var helper = new MimeMessageHelper(message, !attachments.isEmpty(), "UTF-8");
				helper.setFrom(from);
				helper.setTo(m.recipient());
				if (m.replyTo() != null) {
					helper.setReplyTo(m.replyTo());
				}
				helper.setSubject(m.subject());
				helper.setText(m.body(), false);
				for (MailAttachments.Attachment a : attachments) {
					helper.addAttachment(a.fileName(), new org.springframework.core.io.ByteArrayResource(a.content()),
							a.contentType());
				}
				sender.send(message);
				platform.jdbc().sql("UPDATE mail_outbox SET status = 'SENT', sent_at = ?, attempts = attempts + 1 WHERE id = ?")
					.params(now(), m.id())
					.update();
				notify(m.kind(), m.refId(), m.clubId(), true, null);
				sent++;
			}
			catch (MessagingException | RuntimeException e) {
				MailFailure failure = MailFailure.of(e);
				if (failure != MailFailure.PERMANENT) {
					log.info("Mail {} to {} deferred ({}): {}", m.id(), m.recipient(), failure, e.getMessage());
					Duration retry = failure == MailFailure.TRANSIENT ? TRANSIENT_RETRY : Duration.ZERO;
					platform.jdbc().sql("UPDATE mail_outbox SET last_error = ?, next_attempt_at = ? WHERE id = ?")
						.params(e.getMessage(), now().plus(retry), m.id())
						.update();
					if (failure == MailFailure.DAILY_LIMIT) {
						quota.blockUntilNextDay();
					}
					else if (failure == MailFailure.RATE_LIMIT) {
						quota.blockFor(RATE_LIMIT_PAUSE);
					}
					// The next mails would most likely fail the same way.
					break;
				}
				int attempts = m.attempts() + 1;
				boolean last = attempts >= MAX_ATTEMPTS;
				log.warn("Mail {} to {} failed (attempt {}): {}", m.id(), m.recipient(), attempts, e.getMessage());
				platform.jdbc().sql("""
						UPDATE mail_outbox SET attempts = ?, last_error = ?, status = ?, next_attempt_at = ? WHERE id = ?""")
					.params(attempts, e.getMessage(), last ? "FAILED" : "PENDING",
							now().plus(Duration.ofMinutes(5L * attempts)), m.id())
					.update();
				if (last) {
					notify(m.kind(), m.refId(), m.clubId(), false, e.getMessage());
				}
			}
		}
		return sent;
	}

	/** Marks mails still not sent after the maximum age as failed (spec mail-delivery, "Höchstalter"). */
	private void failExpired() {
		record Expired(UUID id, UUID clubId, String kind, UUID refId, String lastError) {
		}
		Duration maxAge = quota.limits().maxAge();
		List<Expired> expired = platform.jdbc().sql("""
				SELECT id, club_id, kind, ref_id, last_error FROM mail_outbox
				WHERE status = 'PENDING' AND created_at < ?""")
			.param(now().minus(maxAge))
			.query(Expired.class)
			.list();
		for (Expired m : expired) {
			String error = "Nicht innerhalb von " + maxAge.toDays()
					+ " Tagen versendet, das Versandkontingent reichte nicht aus"
					+ (m.lastError() == null ? "" : " (letzter Fehler: " + m.lastError() + ")");
			int updated = platform.jdbc().sql("""
					UPDATE mail_outbox SET status = 'FAILED', last_error = ? WHERE id = ? AND status = 'PENDING'""")
				.params(error, m.id())
				.update();
			if (updated > 0) {
				log.warn("Mail {} expired: {}", m.id(), error);
				notify(m.kind(), m.refId(), m.clubId(), false, error);
			}
		}
	}

	private boolean pause(Duration duration) {
		try {
			sleeper.sleep(duration);
			return true;
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return false;
		}
	}

	private void notify(String kind, UUID refId, UUID clubId, boolean sent, String error) {
		listeners.orderedStream().forEach(l -> l.mailFinished(kind, refId, clubId, sent, error));
	}

	private OffsetDateTime now() {
		return OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
	}

}
