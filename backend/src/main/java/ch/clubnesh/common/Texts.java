package ch.clubnesh.common;

import java.util.Locale;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/** Resolves message keys. German is the only language for now; the keys prepare further languages. */
@Component
public class Texts {

	public static final Locale GERMAN = Locale.GERMAN;

	private final MessageSource messages;

	Texts(MessageSource messages) {
		this.messages = messages;
	}

	public String get(String key, Object... args) {
		return messages.getMessage(key, args, GERMAN);
	}

	public String get(ApiException.Text text) {
		return get(text.key(), text.args());
	}

}
