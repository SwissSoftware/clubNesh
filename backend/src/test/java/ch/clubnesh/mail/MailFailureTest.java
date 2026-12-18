package ch.clubnesh.mail;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mail.MailSendException;

import jakarta.mail.MessagingException;

/** Task 3.2: which failures use up an attempt (design decision 3). */
class MailFailureTest {

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			421 Service not available, closing channel              | RATE_LIMIT
			450 Requested mail action not taken: mailbox busy       | RATE_LIMIT
			451 4.7.1 Too many requests, try again later             | RATE_LIMIT
			452 Insufficient system storage                         | RATE_LIMIT
			550 You have reached your daily sending quota            | DAILY_LIMIT
			554 Monthly sending limit exceeded                      | DAILY_LIMIT
			550 Rate limit exceeded                                 | RATE_LIMIT
			550 5.1.1 Mailbox unavailable                           | PERMANENT
			552 5.2.2 Mailbox over quota                            | PERMANENT
			550 simulated SMTP failure                              | PERMANENT
			447 Temporary local problem                             | TRANSIENT
			""")
	void smtpAnswers(String message, MailFailure expected) {
		assertThat(MailFailure.of(new MailSendException(message))).isEqualTo(expected);
	}

	@Test
	void codeInFailedMessages() {
		var failed = new MailSendException(Map.of(new Object(), new MessagingException("451 rate limit exceeded")));
		assertThat(MailFailure.of(failed)).isEqualTo(MailFailure.RATE_LIMIT);
	}

	@Test
	void connectionProblemsAreTransient() {
		assertThat(MailFailure.of(new MailSendException("Mail server connection failed",
				new MessagingException("Could not connect", new ConnectException("refused")))))
			.isEqualTo(MailFailure.TRANSIENT);
		assertThat(MailFailure.of(new MailSendException("Failed messages",
				new MessagingException("Read timed out", new SocketTimeoutException("timeout")))))
			.isEqualTo(MailFailure.TRANSIENT);
	}

	@Test
	void anythingElseIsPermanent() {
		assertThat(MailFailure.of(new IllegalStateException("broken attachment"))).isEqualTo(MailFailure.PERMANENT);
	}

}
