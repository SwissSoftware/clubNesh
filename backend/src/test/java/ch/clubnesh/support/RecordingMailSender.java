package ch.clubnesh.support;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

/** Records sent mails instead of talking SMTP; can simulate SMTP failures. */
public class RecordingMailSender extends JavaMailSenderImpl {

	/** A sent mail with its plain text body. */
	public record Sent(String to, String replyTo, String subject, String body, List<String> attachments) {
	}

	private final List<Sent> sent = new ArrayList<>();
	private final AtomicInteger failures = new AtomicInteger();

	@Override
	public synchronized void send(MimeMessage message) {
		if (failures.get() > 0) {
			failures.decrementAndGet();
			throw new MailSendException("550 simulated SMTP failure");
		}
		try {
			message.saveChanges();
			String replyTo = message.getReplyTo() == null || message.getReplyTo().length == 0
					|| message.getReplyTo()[0].equals(message.getFrom()[0]) ? null : message.getReplyTo()[0].toString();
			sent.add(new Sent(message.getAllRecipients()[0].toString(), replyTo, message.getSubject(), text(message),
					attachments(message)));
		}
		catch (MessagingException | IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String text(MimeMessage message) throws MessagingException, IOException {
		Object content = message.getContent();
		if (content instanceof String s) {
			return s;
		}
		var multipart = (jakarta.mail.Multipart) content;
		for (int i = 0; i < multipart.getCount(); i++) {
			var part = multipart.getBodyPart(i);
			if (part.isMimeType("text/plain")) {
				return (String) part.getContent();
			}
			if (part.getContent() instanceof jakarta.mail.Multipart) {
				var inner = (jakarta.mail.Multipart) part.getContent();
				for (int j = 0; j < inner.getCount(); j++) {
					if (inner.getBodyPart(j).isMimeType("text/plain")) {
						return (String) inner.getBodyPart(j).getContent();
					}
				}
			}
		}
		return "";
	}

	private static List<String> attachments(MimeMessage message) throws MessagingException, IOException {
		var names = new ArrayList<String>();
		if (message.getContent() instanceof jakarta.mail.Multipart multipart) {
			for (int i = 0; i < multipart.getCount(); i++) {
				var part = multipart.getBodyPart(i);
				if (part.getFileName() != null) {
					names.add(part.getFileName());
				}
			}
		}
		return names;
	}

	public synchronized List<Sent> sent() {
		return List.copyOf(sent);
	}

	/** The next {@code count} sends fail. */
	public void failNext(int count) {
		failures.set(count);
	}

	public synchronized void reset() {
		sent.clear();
		failures.set(0);
	}

}
