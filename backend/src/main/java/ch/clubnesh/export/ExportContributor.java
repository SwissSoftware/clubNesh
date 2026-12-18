package ch.clubnesh.export;

import java.io.IOException;
import java.util.zip.ZipOutputStream;

/**
 * Adds files to the data export beyond the table dumps, e.g. the logo or invoice PDFs. Called inside a read-only
 * transaction of the exported club.
 */
public interface ExportContributor {

	void contribute(ZipOutputStream zip) throws IOException;

}
