package ch.clubnesh.event;

import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import ch.clubnesh.common.CsvWriter;
import ch.clubnesh.export.ExportContributor;

/**
 * Readable lists of events, shifts and the signups not yet purged in the data export (spec "Datenexport des Vereins");
 * the raw tables are exported as well.
 */
@Component
class EventExportContributor implements ExportContributor {

	private final JdbcClient jdbc;

	EventExportContributor(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public void contribute(ZipOutputStream zip) throws IOException {
		write(zip, "events.csv", """
				SELECT e.id, e.title, e.description, e.location, e.starts_at, e.ends_at, e.signup_deadline, e.status,
				       e.purged_at, e.created_at,
				       (SELECT count(*) FROM event_signup g JOIN event_shift s ON s.id = g.shift_id WHERE s.event_id = e.id)
				           AS taken,
				       (SELECT coalesce(sum(needed), 0) FROM event_shift s WHERE s.event_id = e.id) AS needed
				FROM event e ORDER BY e.starts_at, e.title""");
		write(zip, "event_shifts.csv", """
				SELECT s.id, s.event_id, e.title AS event, s.task, s.description, s.starts_at, s.ends_at, s.needed,
				       (SELECT count(*) FROM event_signup g WHERE g.shift_id = s.id) AS taken
				FROM event_shift s JOIN event e ON e.id = s.event_id ORDER BY e.starts_at, s.position, s.starts_at""");
		write(zip, "event_signups.csv", """
				SELECT g.id, s.event_id, e.title AS event, g.shift_id, s.task AS shift, g.first_name, g.last_name, g.email,
				       g.phone, g.comment, g.source, g.created_at
				FROM event_signup g JOIN event_shift s ON s.id = g.shift_id JOIN event e ON e.id = s.event_id
				WHERE e.purged_at IS NULL
				ORDER BY e.starts_at, s.starts_at, lower(g.last_name), lower(g.first_name)""");
	}

	private void write(ZipOutputStream zip, String name, String sql) throws IOException {
		zip.putNextEntry(new ZipEntry(name));
		var csv = CsvWriter.open(zip);
		jdbc.sql(sql).query((ResultSetExtractor<Integer>) rs -> {
			var meta = rs.getMetaData();
			var header = new java.util.ArrayList<String>();
			for (int c = 1; c <= meta.getColumnCount(); c++) {
				header.add(meta.getColumnLabel(c));
			}
			csv.row(header);
			int rows = 0;
			while (rs.next()) {
				rows++;
				var row = new java.util.ArrayList<String>();
				for (int c = 1; c <= meta.getColumnCount(); c++) {
					row.add(rs.getString(c));
				}
				csv.row(row);
			}
			return rows;
		});
		csv.flush();
		zip.closeEntry();
	}

}
