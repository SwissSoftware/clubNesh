package ch.clubnesh.billing;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

import org.openpdf.text.pdf.BaseFont;

/**
 * Fonts embedded in invoice PDFs, as in PayNesh: Liberation Sans is bundled in {@code resources/fonts} so umlauts and
 * amounts look the same everywhere. License: {@code fonts/LiberationSans-LICENSE.txt} (SIL OFL 1.1).
 */
final class PdfFonts {

	private static final BaseFont REGULAR = load("fonts/LiberationSans-Regular.ttf");

	private static final BaseFont BOLD = load("fonts/LiberationSans-Bold.ttf");

	private PdfFonts() {
	}

	static BaseFont regular() {
		return REGULAR;
	}

	static BaseFont bold() {
		return BOLD;
	}

	private static BaseFont load(String resource) {
		try (InputStream in = PdfFonts.class.getClassLoader().getResourceAsStream(resource)) {
			if (in == null) {
				throw new IllegalStateException("Font not found on the classpath: " + resource);
			}
			return BaseFont.createFont(resource, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
