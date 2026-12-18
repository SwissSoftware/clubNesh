package ch.clubnesh.mail;

import java.util.List;
import java.util.UUID;

/**
 * Supplies attachments for queued mails when they are sent, e.g. the invoice PDF for a mail of kind {@code INVOICE}.
 * PDFs are created on demand from the invoice snapshot and never stored (design decision 7).
 */
public interface MailAttachments {

	record Attachment(String fileName, String contentType, byte[] content) {
	}

	/** Attachments for the mail, or an empty list if this provider does not handle {@code kind}. */
	List<Attachment> attachments(String kind, UUID refId, UUID clubId);

}
