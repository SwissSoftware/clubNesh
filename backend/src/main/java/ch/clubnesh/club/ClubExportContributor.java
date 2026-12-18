package ch.clubnesh.club;

import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import ch.clubnesh.common.CsvWriter;
import ch.clubnesh.export.ExportContributor;

/** Logo and the club's users with their roles in the data export. */
@Component
class ClubExportContributor implements ExportContributor {

	private final JdbcClient jdbc;
	private final ClubSettingsService settings;

	ClubExportContributor(JdbcClient jdbc, ClubSettingsService settings) {
		this.jdbc = jdbc;
		this.settings = settings;
	}

	@Override
	public void contribute(ZipOutputStream zip) throws IOException {
		var logo = settings.logo();
		if (logo.isPresent()) {
			zip.putNextEntry(new ZipEntry(logo.get().contentType().equals("image/png") ? "logo.png" : "logo.jpg"));
			zip.write(logo.get().bytes());
			zip.closeEntry();
		}
		zip.putNextEntry(new ZipEntry("users.csv"));
		var csv = CsvWriter.open(zip);
		csv.row("user_id", "email", "display_name", "role", "granted_at");
		jdbc.sql("""
				SELECT u.id, u.email, u.display_name, r.role, r.granted_at
				FROM user_club_role r JOIN app_user u ON u.id = r.user_id ORDER BY u.email, r.role""")
			.query((rs, n) -> java.util.List.of(rs.getString(1), rs.getString(2), String.valueOf(rs.getString(3)),
					rs.getString(4), rs.getString(5)))
			.list()
			.forEach(csv::row);
		csv.flush();
		zip.closeEntry();
	}

}
