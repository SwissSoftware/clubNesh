package ch.clubnesh.export;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import ch.clubnesh.audit.Audit;
import ch.clubnesh.auth.CurrentUser;
import ch.clubnesh.auth.Tokens;
import ch.clubnesh.club.PlatformClubService.ClubDeletionListener;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.BackgroundJobs;
import ch.clubnesh.common.CsvWriter;
import ch.clubnesh.common.PlatformDb;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.common.Texts;
import ch.clubnesh.mail.MailOutbox;
import ch.clubnesh.mail.OutgoingMail;

/**
 * Complete export of a club's data (spec club-tenancy, "Vereinsdaten exportieren"): a ZIP with one CSV per table that
 * has {@code club_id}, read through row-level security, plus files from {@link ExportContributor}s. New tables are
 * exported without further code. Binary columns are left out of the CSVs and exported as files by contributors.
 */
@Service
public class DataExportService implements ClubDeletionListener {

	static final Duration VALIDITY = Duration.ofHours(24);

	private static final Logger log = LoggerFactory.getLogger(DataExportService.class);

	/** Tables not exported: the export bookkeeping itself. */
	private static final List<String> SKIPPED = List.of("data_export");

	private final JdbcClient jdbc;
	private final PlatformDb platform;
	private final TransactionTemplate tx;
	private final BackgroundJobs jobs;
	private final Audit audit;
	private final Clock clock;
	private final ObjectProvider<ExportContributor> contributors;
	private final Path directory;
	private final String appUrl;
	private final MailOutbox outbox;
	private final Texts texts;

	DataExportService(JdbcClient jdbc, PlatformDb platform, TransactionTemplate tx, BackgroundJobs jobs, Audit audit,
			Clock clock, ObjectProvider<ExportContributor> contributors,
			@Value("${clubnesh.export-dir:./data/exports}") Path directory, @Value("${clubnesh.app-url}") String appUrl,
			MailOutbox outbox, Texts texts) {
		this.outbox = outbox;
		this.texts = texts;
		this.jdbc = jdbc;
		this.platform = platform;
		this.tx = tx;
		this.jobs = jobs;
		this.audit = audit;
		this.clock = clock;
		this.contributors = contributors;
		this.directory = directory;
		this.appUrl = appUrl;
	}

	public record ExportStatus(UUID id, String status, OffsetDateTime createdAt, OffsetDateTime expiresAt,
			String downloadUrl) {
	}

	/** Starts an export of the current club; logged as "Datenexport". */
	public ExportStatus request() {
		UUID club = TenantContext.require();
		var user = CurrentUser.get();
		String token = Tokens.newToken();
		UUID id = tx.execute(s -> {
			UUID created = jdbc.sql("""
					INSERT INTO data_export (club_id, requested_by, status, token_hash, created_at)
					VALUES (?, ?, 'PENDING', ?, ?) RETURNING id""")
				.params(club, user.userId(), Tokens.hash(token), now())
				.query(UUID.class)
				.single();
			audit.record(Audit.DATA_EXPORT, created.toString(), Map.of());
			return created;
		});
		jobs.submit(club, () -> run(id, downloadUrl(token), user.email()));
		return status(id, token);
	}

	private String downloadUrl(String token) {
		return appUrl + "/api/exports/download/" + token;
	}

	public ExportStatus status(UUID id) {
		return status(id, null);
	}

	private ExportStatus status(UUID id, String token) {
		return tx.execute(s -> jdbc.sql("SELECT id, status, created_at, expires_at FROM data_export WHERE id = ?")
			.param(id)
			.query((rs, n) -> new ExportStatus(rs.getObject("id", UUID.class), rs.getString("status"),
					rs.getObject("created_at", OffsetDateTime.class), rs.getObject("expires_at", OffsetDateTime.class),
					token == null ? null : downloadUrl(token)))
			.optional()
			.orElseThrow(() -> ApiException.notFound("export")));
	}

	/** Writes the ZIP and mails the link. Runs in the background for the club in the context. */
	void run(UUID id, String downloadUrl, String requestedBy) {
		try {
			Files.createDirectories(directory);
			String fileName = id + ".zip";
			Path file = directory.resolve(fileName);
			tx.execute(s -> jdbc.sql("UPDATE data_export SET status = 'RUNNING' WHERE id = ?").param(id).update());
			var readOnly = new TransactionTemplate(tx.getTransactionManager());
			readOnly.setReadOnly(true);
			readOnly.executeWithoutResult(s -> write(file));
			tx.executeWithoutResult(s -> {
				jdbc.sql("""
						UPDATE data_export SET status = 'DONE', file_name = ?, finished_at = ?, expires_at = ? WHERE id = ?""")
					.params(fileName, now(), now().plus(VALIDITY), id)
					.update();
				outbox.queue(new OutgoingMail(TenantContext.require(), "DATA_EXPORT", id, requestedBy, null,
						texts.get("mail.export.subject"), texts.get("mail.export.body", downloadUrl)));
			});
		}
		catch (RuntimeException | IOException e) {
			log.error("Export {} failed", id, e);
			tx.execute(s -> jdbc.sql("UPDATE data_export SET status = 'FAILED', finished_at = ? WHERE id = ?")
				.params(now(), id)
				.update());
		}
	}

	private void write(Path file) {
		try (OutputStream out = Files.newOutputStream(file); var zip = new ZipOutputStream(out)) {
			for (String table : clubTables()) {
				zip.putNextEntry(new ZipEntry(table + ".csv"));
				dumpTable(table, zip);
				zip.closeEntry();
			}
			for (ExportContributor contributor : contributors.orderedStream().toList()) {
				contributor.contribute(zip);
			}
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Tables with club_id, from the catalog. */
	List<String> clubTables() {
		return jdbc.sql("""
				SELECT c.relname FROM pg_class c
				JOIN pg_namespace n ON n.oid = c.relnamespace
				WHERE n.nspname = 'public' AND c.relkind IN ('r', 'p')
				  AND has_table_privilege(c.oid, 'SELECT')
				  AND (c.relname = 'club' OR EXISTS (SELECT 1 FROM pg_attribute a
				      WHERE a.attrelid = c.oid AND a.attname = 'club_id' AND NOT a.attisdropped))
				ORDER BY c.relname""")
			.query(String.class)
			.list()
			.stream()
			.filter(t -> !SKIPPED.contains(t))
			.toList();
	}

	private void dumpTable(String table, OutputStream out) {
		// Table names come from the catalog, never from user input.
		var csv = CsvWriter.open(out);
		jdbc.sql("SELECT * FROM " + table + " ORDER BY 1").query((ResultSetExtractor<Integer>) rs -> {
			// The header comes from the metadata, so empty tables have one too.
			List<Integer> columns = header(rs.getMetaData(), csv);
			int rows = 0;
			while (rs.next()) {
				rows++;
				var row = new ArrayList<String>();
				for (int c : columns) {
					row.add(rs.getString(c));
				}
				csv.row(row);
			}
			return rows;
		});
		csv.flush();
	}

	private static List<Integer> header(ResultSetMetaData meta, CsvWriter csv) throws SQLException {
		var columns = new ArrayList<Integer>();
		var names = new ArrayList<String>();
		for (int c = 1; c <= meta.getColumnCount(); c++) {
			int type = meta.getColumnType(c);
			if (type == Types.BINARY || type == Types.VARBINARY || type == Types.LONGVARBINARY || type == Types.BLOB) {
				continue;
			}
			columns.add(c);
			names.add(meta.getColumnName(c));
		}
		csv.row(names);
		return columns;
	}

	/** The file of a valid download token, without club context (the link works for 24 hours). */
	public Optional<Path> download(String token) {
		return platform.jdbc().sql("""
				SELECT file_name FROM data_export WHERE token_hash = ? AND status = 'DONE' AND expires_at > ?""")
			.params(Tokens.hash(token), now())
			.query(String.class)
			.optional()
			.map(directory::resolve)
			.filter(Files::exists);
	}

	/** Removes expired export files every hour. */
	@Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT5M")
	void deleteExpired() {
		platform.jdbc().sql("SELECT file_name FROM data_export WHERE expires_at <= ? AND file_name IS NOT NULL")
			.param(now())
			.query(String.class)
			.list()
			.forEach(this::deleteFile);
	}

	@Override
	public void clubDeleted(UUID clubId) {
		// The rows are gone with the club; its files have the export id as name. Remove all files no row knows.
		var known = platform.jdbc().sql("SELECT file_name FROM data_export WHERE file_name IS NOT NULL")
			.query(String.class)
			.list();
		try (var files = Files.list(directory)) {
			files.filter(f -> !known.contains(f.getFileName().toString())).forEach(f -> deleteFile(f.getFileName().toString()));
		}
		catch (IOException e) {
			log.warn("Could not clean export directory after deleting club {}", clubId, e);
		}
	}

	private void deleteFile(String name) {
		try {
			Files.deleteIfExists(directory.resolve(name));
		}
		catch (IOException e) {
			log.warn("Could not delete export file {}", name, e);
		}
	}

	private OffsetDateTime now() {
		return OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
	}

}
