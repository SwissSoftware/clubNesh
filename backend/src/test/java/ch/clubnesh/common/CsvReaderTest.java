package ch.clubnesh.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;

class CsvReaderTest {

	@Test
	void utf8CommaQuotedMultiline() {
		var r = CsvReader.read("\"Nachname\",\"Bemerkungen\"\n\"Müller\",\"Mama: Ana\nSchuhgrösse: 38\"\n\"Beispiel\",\"\"\"x\"\"\"\n"
			.getBytes(StandardCharsets.UTF_8));
		assertThat(r.charset()).isEqualTo(StandardCharsets.UTF_8);
		assertThat(r.separator()).isEqualTo(',');
		assertThat(r.header()).containsExactly("Nachname", "Bemerkungen");
		assertThat(r.rows()).hasSize(2);
		assertThat(r.rows().get(0).fields()).containsExactly("Müller", "Mama: Ana\nSchuhgrösse: 38");
		assertThat(r.rows().get(1).line()).isEqualTo(3);
		assertThat(r.rows().get(1).get(1)).isEqualTo("\"x\"");
	}

	@Test
	void windows1252SemicolonBomCrlf() {
		var cp = CsvReader.read("Nachname;Ort\r\nMüller;Zürich\r\n\r\n".getBytes(CsvReader.WINDOWS_1252));
		assertThat(cp.charset()).isEqualTo(CsvReader.WINDOWS_1252);
		assertThat(cp.separator()).isEqualTo(';');
		assertThat(cp.rows()).extracting(CsvReader.Row::fields).containsExactly(List.of("Müller", "Zürich"));

		var bom = CsvReader.read("\uFEFFNachname,Ort\r\nMuster,Bern".getBytes(StandardCharsets.UTF_8));
		assertThat(bom.header()).containsExactly("Nachname", "Ort");
		assertThat(bom.rows().getFirst().fields()).containsExactly("Muster", "Bern");
	}

}
