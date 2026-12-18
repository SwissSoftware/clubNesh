package ch.clubnesh.mail;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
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
 * mails up to {@link #MAX_ATTEMPTS} times.
 */
@Service
public class MailOutbox {

	static final int MAX_ATTEMPTS = 3;

	private static final Logger log = LoggerFactory.getLogger(MailOutbox.class);

	private final JdbcClient jdbc;
	private final PlatformDb platform;
	private final JavaMailSender sender;
	private final Clock clock;
	private final ObjectProvider<MailStatusListener> listeners;
	private final ObjectProvider<MailAttachments> attachmentProviders;
	private final String from;
	private final int batchSize;
	private final boolean schedulerEnabled;

	MailOutbox(JdbcClient jdbc, PlatformDb platform, JavaMailSender sender, Clock clock,
			ObjectProvider<MailStatusListener> listeners, ObjectProvider<MailAttachments> attachmentProviders,
			@Value("${clubnesh.mail.from}") String from,
			@Value("${clubnesh.mail.batch-size:30}") int batchSize,
			@Value("${clubnesh.mail.scheduler-enabled:true}") boolean schedulerEnabled) {
		this.jdbc = jdbc;
		this.platform = platform;
		this.sender = sender;
		this.clock = clock;
		this.listeners = listeners;
		this.attachmentProviders = attachmentProviders;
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
				INSERT INTO mail_outbox (club_id, kind, ref_id, recipient, reply_to, subject, body, next_attempt_at, created_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
			.params(mail.clubId(), mail.kind(), mail.refId(), mail.recipient(), mail.replyTo(), mail.subject(),
					mail.body(), now, now)
			.query(UUID.class)
			.single();
	}

	@Scheduled(fixedDelayString = "${clubnesh.mail.interval:10s}")
	void scheduledSend() {
		if (schedulerEnabled) {
			sendPending();
		}
	}

	/** Sends up to one batch of due mails; returns how many were sent. */
	public int sendPending() {
		record Pending(UUID id, UUID clubId, String kind, UUID refId, String recipient, String replyTo, String subject,
				String body, int attempts) {
		}
		List<Pending> due = platform.jdbc().sql("""
				SELECT id, club_id, kind, ref_id, recipient, reply_to, subject, body, attempts FROM mail_outbox
				WHERE status = 'PENDING' AND next_attempt_at <= ? ORDER BY created_at LIMIT ?""")
			.params(now(), batchSize)
			.query(Pending.class)
			.list();
		int sent = 0;
		for (Pending m : due) {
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

	private void notify(String kind, UUID refId, UUID clubId, boolean sent, String error) {
		listeners.orderedStream().forEach(l -> l.mailFinished(kind, refId, clubId, sent, error));
	}

	private OffsetDateTime now() {
		return OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
	}

}
