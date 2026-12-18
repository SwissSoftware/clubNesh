package ch.clubnesh.member;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.common.CsvWriter;
import ch.clubnesh.member.CustomFieldService.CustomField;
import ch.clubnesh.member.MemberColumns.Column;
import ch.clubnesh.member.MemberData.Guardian;
import ch.clubnesh.member.MemberSearch.Filter;

/**
 * Member export (spec member-management, "Mitglieder exportieren"): UTF-8 with BOM, Clubdesk column names plus
 * ClubNesh columns. An unchanged export is imported again by the ClubNesh profile without changes.
 */
@Service
@Transactional(readOnly = true)
public class MemberExport {

	private final MemberSearch search;
	private final MemberService members;
	private final CustomFieldService customFields;
	MemberExport(MemberSearch search, MemberService members, CustomFieldService customFields) {
		this.search = search;
		this.members = members;
		this.customFields = customFields;
	}

	public void write(Filter filter, OutputStream out) {
		List<CustomField> fields = customFields.list();
		var header = new ArrayList<String>();
		header.add(MemberColumns.NUMBER);
		for (Column c : MemberColumns.MEMBER) {
			header.add(c.header());
			if (c.header().equals("Geburtsdatum")) {
				header.add("Jahrgang");
			}
		}
		header.add(MemberColumns.GROUPS);
		header.add(MemberColumns.REMARKS);
		header.add(MemberColumns.HOUSEHOLD);
		for (int p = 1; p <= 2; p++) {
			for (String part : MemberColumns.GUARDIAN_PARTS) {
				header.add(MemberColumns.guardianColumn(p, part));
			}
		}
		fields.forEach(f -> header.add(MemberColumns.CUSTOM_PREFIX + f.name()));

		var csv = CsvWriter.open(out);
		csv.row(header);
		Map<UUID, Long> numbers = new HashMap<>();
		var rows = search.search(filter);
		for (var row : rows) {
			MemberData m = members.get(row.id());
			var values = MemberService.values(m);
			var line = new ArrayList<String>();
			line.add(String.valueOf(m.number()));
			for (Column c : MemberColumns.MEMBER) {
				line.add(MemberColumns.format(c.kind(), values.get(MemberService.COLUMNS.indexOf(c.dbColumn()))));
				if (c.header().equals("Geburtsdatum")) {
					line.add(m.birthDate() == null ? "" : String.valueOf(m.birthDate().getYear()));
				}
			}
			line.add(String.join(", ", m.groups().stream()
				.map(g -> new MemberColumns.GroupRef(g.group(), g.function()).text())
				.toList()));
			line.add(m.remarks() == null ? "" : m.remarks());
			line.add(m.householdId() == null ? "" : m.householdId().toString().substring(0, 8));
			for (int p = 0; p < 2; p++) {
				Guardian g = p < m.guardians().size() ? m.guardians().get(p) : null;
				if (g == null) {
					MemberColumns.GUARDIAN_PARTS.forEach(x -> line.add(""));
					continue;
				}
				line.add(nz(g.relation()));
				line.add(nz(g.name()));
				line.add(nz(g.email()));
				line.add(nz(g.phone()));
				line.add(nz(g.street()));
				line.add(nz(g.postalCode()));
				line.add(nz(g.city()));
				line.add(g.linkedMemberId() == null ? ""
						: String.valueOf(numbers.computeIfAbsent(g.linkedMemberId(), id -> members.get(id).number())));
			}
			fields.forEach(f -> line.add(nz(m.customFields().get(f.name()))));
			csv.row(line);
		}
		csv.flush();
	}

	private static String nz(String s) {
		return s == null ? "" : s;
	}

}
