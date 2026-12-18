package ch.clubnesh.mail;

import java.util.UUID;

/**
 * A mail to queue. {@code kind} and {@code refId} identify what it belongs to (e.g. an invoice), so
 * {@link MailStatusListener}s can record the send status.
 */
public record OutgoingMail(UUID clubId, String kind, UUID refId, String recipient, String replyTo, String subject,
		String body) {
}
