package ch.clubnesh.common;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;

/**
 * An error that maps directly to an RFC 9457 problem response. Detail and field errors are message keys with
 * arguments ({@code i18n/messages*.properties}), so the texts can be translated later.
 */
public class ApiException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	/** A message key with its arguments. */
	public record Text(String key, Object... args) {

		@Override
		public String toString() {
			return args.length == 0 ? key : key + Arrays.toString(args);
		}

	}

	private final HttpStatus status;

	private final transient Text detail;

	private final transient Map<String, Text> fieldErrors = new LinkedHashMap<>();

	private final transient Map<String, Object> properties = new LinkedHashMap<>();

	private ApiException(HttpStatus status, Text detail) {
		super(detail.toString());
		this.status = status;
		this.detail = detail;
	}

	public static ApiException of(HttpStatus status, String key, Object... args) {
		return new ApiException(status, new Text(key, args));
	}

	/** 400 "Validation failed" with one field error. */
	public static ApiException validation(String field, String key, Object... args) {
		return new ApiException(HttpStatus.BAD_REQUEST, new Text("error.validationFailed")).field(field, key, args);
	}

	/** 400 "Validation failed" without field errors yet; add them with {@link #field}. */
	public static ApiException validation() {
		return new ApiException(HttpStatus.BAD_REQUEST, new Text("error.validationFailed"));
	}

	/** 404 for {@code what}, e.g. {@code member}: message key {@code error.notFound.member}. */
	public static ApiException notFound(String what) {
		return of(HttpStatus.NOT_FOUND, "error.notFound." + what);
	}

	public static ApiException conflict(String key, Object... args) {
		return of(HttpStatus.CONFLICT, key, args);
	}

	public static ApiException forbidden() {
		return of(HttpStatus.FORBIDDEN, "error.forbidden");
	}

	public ApiException field(String field, String key, Object... args) {
		fieldErrors.put(field, new Text(key, args));
		return this;
	}

	public ApiException with(String name, Object value) {
		properties.put(name, value);
		return this;
	}

	public boolean hasFieldErrors() {
		return !fieldErrors.isEmpty();
	}

	public HttpStatus status() {
		return status;
	}

	public Text detail() {
		return detail;
	}

	public Map<String, Text> fieldErrors() {
		return fieldErrors;
	}

	public Map<String, Object> properties() {
		return properties;
	}

}
