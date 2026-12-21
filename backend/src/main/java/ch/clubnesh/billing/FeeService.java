package ch.clubnesh.billing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.billing.FeeCalculator.FamilyPackage;
import ch.clubnesh.billing.FeeCalculator.FeeAssignment;
import ch.clubnesh.billing.FeeCalculator.FeeMember;
import ch.clubnesh.billing.FeeCalculator.FunctionFee;
import ch.clubnesh.billing.FeeCalculator.GroupFee;
import ch.clubnesh.billing.FeeCalculator.Household;
import ch.clubnesh.billing.FeeCalculator.Input;
import ch.clubnesh.billing.FeeCalculator.Line;
import ch.clubnesh.billing.FeeCalculator.LineKind;
import ch.clubnesh.billing.FeeCalculator.Membership;
import ch.clubnesh.billing.FeeCalculator.Result;
import ch.clubnesh.billing.FeeCalculator.Rule;
import ch.clubnesh.billing.FeeCalculator.Rules;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.member.HouseholdService;
import ch.clubnesh.member.MemberService;

/**
 * Fee rules of the club (group and function fees, family packages, limits) and the fee preview (spec membership-fees).
 * Loads the data for {@link FeeCalculator}; the preview never writes anything.
 */
@Service
@Transactional
public class FeeService {

	public record Settings(int childMaxAge, int adultMinAge, BigDecimal leaderDiscount) {
	}

	public record GroupFeeView(UUID id, String name, String type, boolean archived, BigDecimal annualFee) {
	}

	public record FunctionFeeView(UUID id, String name, boolean leader, BigDecimal fee) {
	}

	public record PackageView(UUID id, String name, BigDecimal amount, int adults) {
	}

	public record FeeRules(Settings settings, List<GroupFeeView> groups, List<FunctionFeeView> functions,
			List<PackageView> packages) {
	}

	public record PackageInput(String name, BigDecimal amount, Integer adults) {
	}

	// ---------------------------------------------------------------- preview output

	public record MemberRef(UUID id, String name) {
	}

	public record PreviewLine(LineKind kind, String description, BigDecimal amount) {
	}

	public record PreviewRecipient(Rule rule, UUID householdId, MemberRef recipient, List<MemberRef> members,
			List<PreviewLine> lines, BigDecimal total, boolean child) {
	}

	public record PreviewReview(FeeCalculator.ReviewReason reason, UUID householdId, List<MemberRef> members) {
	}

	public record PackageTotal(String name, int count, BigDecimal amount) {
	}

	/** Sums per rule: packages by name, individual invoices (children apart), group and function fees, discounts. */
	public record Totals(List<PackageTotal> packages, int individual, int individualChildren, int functionFees,
			BigDecimal groupFeeAmount, BigDecimal functionFeeAmount, BigDecimal packageAmount, BigDecimal discountAmount,
			BigDecimal total, int recipients) {
	}

	/**
	 * A recipient with shipping by e-mail but no address (spec membership-fees, "Empfänger ohne E-Mail in der
	 * Vorschau"): the invoice will be printed. {@code recipient} carries the name the invoice is addressed to.
	 */
	public record MissingEmail(Rule rule, UUID householdId, MemberRef recipient, List<MemberRef> members) {
	}

	public record Preview(LocalDate referenceDate, List<UUID> groupIds, List<PreviewRecipient> recipients,
			Totals totals, List<PreviewReview> reviews, List<MissingEmail> missingEmail) {
	}

	private final JdbcClient jdbc;
	private final InvoiceRecipients invoiceRecipients;

	FeeService(JdbcClient jdbc, InvoiceRecipients invoiceRecipients) {
		this.jdbc = jdbc;
		this.invoiceRecipients = invoiceRecipients;
	}

	// ---------------------------------------------------------------- rules

	@Transactional(readOnly = true)
	public FeeRules rules() {
		return new FeeRules(settings(), jdbc.sql("""
				SELECT id, name, type, archived_at IS NOT NULL AS archived, annual_fee FROM training_group
				ORDER BY archived_at IS NOT NULL, lower(name)""").query(GroupFeeView.class).list(),
				jdbc.sql("SELECT id, name, is_leader AS leader, fee FROM group_function ORDER BY lower(name)")
					.query(FunctionFeeView.class)
					.list(),
				packages());
	}

	@Transactional(readOnly = true)
	public Settings settings() {
		return jdbc.sql("SELECT child_max_age, adult_min_age, leader_discount FROM fee_settings").query(Settings.class)
			.optional()
			.orElse(new Settings(16, 18, BigDecimal.ZERO));
	}

	public Settings updateSettings(Settings in) {
		var error = ApiException.validation();
		if (in.childMaxAge() < 0 || in.childMaxAge() > 30) {
			error.field("childMaxAge", "error.fee.age");
		}
		if (in.adultMinAge() <= in.childMaxAge() || in.adultMinAge() > 30) {
			error.field("adultMinAge", "error.fee.adultAge");
		}
		if (in.leaderDiscount() == null || in.leaderDiscount().signum() < 0) {
			error.field("leaderDiscount", "error.fee.amount");
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
		jdbc.sql("""
				INSERT INTO fee_settings (club_id, child_max_age, adult_min_age, leader_discount) VALUES (?, ?, ?, ?)
				ON CONFLICT (club_id) DO UPDATE SET child_max_age = excluded.child_max_age,
				    adult_min_age = excluded.adult_min_age, leader_discount = excluded.leader_discount""")
			.params(TenantContext.require(), in.childMaxAge(), in.adultMinAge(), money(in.leaderDiscount()))
			.update();
		return settings();
	}

	public GroupFeeView setGroupFee(UUID groupId, BigDecimal fee) {
		checkAmount("annualFee", fee, true);
		if (jdbc.sql("UPDATE training_group SET annual_fee = ? WHERE id = ?").params(money(fee), groupId).update() == 0) {
			throw ApiException.notFound("group");
		}
		return jdbc.sql("""
				SELECT id, name, type, archived_at IS NOT NULL AS archived, annual_fee FROM training_group WHERE id = ?""")
			.param(groupId).query(GroupFeeView.class).single();
	}

	public FunctionFeeView setFunctionFee(UUID functionId, BigDecimal fee) {
		checkAmount("fee", fee, true);
		if (jdbc.sql("UPDATE group_function SET fee = ? WHERE id = ?").params(money(fee), functionId).update() == 0) {
			throw ApiException.notFound("function");
		}
		return jdbc.sql("SELECT id, name, is_leader AS leader, fee FROM group_function WHERE id = ?").param(functionId)
			.query(FunctionFeeView.class).single();
	}

	@Transactional(readOnly = true)
	public List<PackageView> packages() {
		return jdbc.sql("SELECT id, name, amount, adults FROM family_package ORDER BY adults, lower(name)")
			.query(PackageView.class)
			.list();
	}

	public PackageView createPackage(PackageInput in) {
		validate(in);
		try {
			UUID id = jdbc.sql("INSERT INTO family_package (club_id, name, amount, adults) VALUES (?, ?, ?, ?) RETURNING id")
				.params(TenantContext.require(), in.name().trim(), money(in.amount()), in.adults())
				.query(UUID.class)
				.single();
			return new PackageView(id, in.name().trim(), money(in.amount()), in.adults());
		}
		catch (DuplicateKeyException e) {
			throw ApiException.validation("name", "error.fee.packageDuplicate");
		}
	}

	public PackageView updatePackage(UUID id, PackageInput in) {
		validate(in);
		try {
			if (jdbc.sql("UPDATE family_package SET name = ?, amount = ?, adults = ? WHERE id = ?")
				.params(in.name().trim(), money(in.amount()), in.adults(), id)
				.update() == 0) {
				throw ApiException.notFound("package");
			}
		}
		catch (DuplicateKeyException e) {
			throw ApiException.validation("name", "error.fee.packageDuplicate");
		}
		return new PackageView(id, in.name().trim(), money(in.amount()), in.adults());
	}

	public void deletePackage(UUID id) {
		if (jdbc.sql("DELETE FROM family_package WHERE id = ?").param(id).update() == 0) {
			throw ApiException.notFound("package");
		}
	}

	private static void validate(PackageInput in) {
		var error = ApiException.validation();
		if (in.name() == null || in.name().isBlank()) {
			error.field("name", "error.fee.packageName");
		}
		if (in.amount() == null || in.amount().signum() < 0) {
			error.field("amount", "error.fee.amount");
		}
		if (in.adults() == null || in.adults() < 1 || in.adults() > 9) {
			error.field("adults", "error.fee.packageAdults");
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
	}

	private static void checkAmount(String field, BigDecimal amount, boolean nullable) {
		if ((amount == null && !nullable) || (amount != null && amount.signum() < 0)) {
			throw ApiException.validation(field, "error.fee.amount");
		}
	}

	static BigDecimal money(BigDecimal amount) {
		return amount == null ? null : amount.setScale(2, java.math.RoundingMode.HALF_UP);
	}

	// ---------------------------------------------------------------- calculation

	/** Loads everything for {@link FeeCalculator} and runs it. */
	@Transactional(readOnly = true)
	public Result calculate(LocalDate referenceDate, Set<UUID> groupIds) {
		return FeeCalculator.calculate(input(referenceDate, groupIds));
	}

	@Transactional(readOnly = true)
	public Input input(LocalDate referenceDate, Set<UUID> groupIds) {
		if (referenceDate == null) {
			throw ApiException.validation("referenceDate", "error.fee.referenceDate");
		}
		if (groupIds == null || groupIds.isEmpty()) {
			throw ApiException.validation("groupIds", "error.fee.groups");
		}
		Map<UUID, GroupFee> groups = jdbc.sql("SELECT id, name, annual_fee FROM training_group").query(GroupFee.class)
			.list().stream().collect(Collectors.toMap(GroupFee::id, Function.identity()));
		if (!groups.keySet().containsAll(groupIds)) {
			throw ApiException.validation("groupIds", "error.fee.unknownGroup");
		}
		Map<UUID, FunctionFee> functions = jdbc.sql("SELECT id, name, fee, is_leader AS leader FROM group_function")
			.query(FunctionFee.class).list().stream().collect(Collectors.toMap(FunctionFee::id, Function.identity()));

		record MembershipRow(UUID memberId, UUID groupId, UUID functionId) {
		}
		var memberships = new HashMap<UUID, List<Membership>>();
		jdbc.sql("""
				SELECT member_id, group_id, function_id FROM group_membership
				WHERE valid_from <= ? AND (valid_to IS NULL OR valid_to >= ?)""")
			.params(referenceDate, referenceDate)
			.query(MembershipRow.class)
			.list()
			.forEach(r -> memberships.computeIfAbsent(r.memberId(), k -> new ArrayList<>())
				.add(new Membership(r.groupId(), r.functionId())));

		record MemberRow(UUID id, String firstName, String lastName, String company, LocalDate birthDate, String status,
				LocalDate exitDate) {
		}
		List<FeeMember> members = jdbc.sql("""
				SELECT id, first_name, last_name, company, birth_date, status, exit_date FROM member ORDER BY number""")
			.query(MemberRow.class)
			.list()
			.stream()
			.filter(m -> memberships.containsKey(m.id()))
			.map(m -> new FeeMember(m.id(), m.firstName(), m.lastName(), m.company(), m.birthDate(),
					"LEFT".equals(m.status()) && (m.exitDate() == null || m.exitDate().isBefore(referenceDate)),
					List.copyOf(memberships.get(m.id()))))
			.toList();

		// Without a chosen recipient the household's default applies (oldest adult with e-mail, design decision 12),
		// not whichever adult the package happens to cover first.
		record HouseholdRow(UUID householdId, UUID recipientMemberId, UUID memberId, LocalDate birthDate,
				String email) {
		}
		var rowsByHousehold = new LinkedHashMap<UUID, List<HouseholdRow>>();
		jdbc.sql("""
				SELECT h.id AS household_id, h.recipient_member_id, hm.member_id, m.birth_date, m.email
				FROM household h JOIN household_member hm ON hm.household_id = h.id
				JOIN member m ON m.id = hm.member_id ORDER BY h.created_at, h.id, m.number""")
			.query(HouseholdRow.class)
			.list()
			.forEach(r -> rowsByHousehold.computeIfAbsent(r.householdId(), k -> new ArrayList<>()).add(r));
		var households = new ArrayList<Household>();
		rowsByHousehold.forEach((id, rows) -> {
			UUID recipient = rows.getFirst().recipientMemberId();
			if (recipient == null) {
				recipient = HouseholdService.defaultRecipient(rows.stream()
					.map(r -> new HouseholdService.HouseholdMember(r.memberId(), null, r.birthDate(), r.email(), false))
					.toList(), referenceDate);
			}
			households.add(new Household(id, recipient, rows.stream().map(HouseholdRow::memberId).toList()));
		});

		List<Set<UUID>> suggestions = jdbc.sql("SELECT member_a, member_b FROM household_suggestion ORDER BY created_at")
			.query((rs, n) -> Set.of(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
			.list();

		Settings s = settings();
		List<FamilyPackage> packages = packages().stream()
			.map(p -> new FamilyPackage(p.id(), p.name(), p.amount(), p.adults()))
			.toList();
		return new Input(referenceDate, Set.copyOf(groupIds), groups, functions, members,
				List.copyOf(households), suggestions,
				new Rules(s.childMaxAge(), s.adultMinAge(), s.leaderDiscount(), packages));
	}

	/** The preview: recipients with rules and amounts, totals per rule, cases to check. Stores nothing. */
	@Transactional(readOnly = true)
	public Preview preview(LocalDate referenceDate, Set<UUID> groupIds) {
		Input input = input(referenceDate, groupIds);
		Result result = FeeCalculator.calculate(input);
		Map<UUID, String> names = new HashMap<>();
		jdbc.sql("SELECT id, first_name, last_name, company FROM member")
			.query((rs, n) -> {
				names.put(rs.getObject(1, UUID.class),
						MemberService.displayName(rs.getString(2), rs.getString(3), rs.getString(4)));
				return null;
			})
			.list();
		Function<UUID, MemberRef> ref = id -> new MemberRef(id, names.get(id));

		var recipients = new ArrayList<PreviewRecipient>();
		var missingEmail = new ArrayList<MissingEmail>();
		for (FeeAssignment a : result.assignments()) {
			Invoices.Recipient r = invoiceRecipients.forAssignment(a);
			if (!"POST".equals(r.shipping()) && (r.email() == null || r.email().isBlank())) {
				missingEmail.add(new MissingEmail(a.rule(), a.householdId(), new MemberRef(r.memberId(), r.name()),
						a.memberIds().stream().map(ref).toList()));
			}
			recipients.add(new PreviewRecipient(a.rule(), a.householdId(), ref.apply(a.recipientMemberId()),
					a.memberIds().stream().map(ref).toList(),
					a.lines().stream().map(l -> new PreviewLine(l.kind(), l.description(), l.amount())).toList(),
					a.total(), a.child()));
		}
		recipients.sort(java.util.Comparator.comparing((PreviewRecipient r) -> r.rule() != Rule.PACKAGE)
			.thenComparing(r -> String.valueOf(r.recipient().name()).toLowerCase()));
		var reviews = result.reviews().stream()
			.map(r -> new PreviewReview(r.reason(), r.householdId(), r.memberIds().stream().map(ref).toList()))
			.toList();
		missingEmail.sort(java.util.Comparator.comparing(m -> String.valueOf(m.recipient().name()).toLowerCase()));
		return new Preview(referenceDate, List.copyOf(groupIds), recipients, totals(result, input), reviews,
				missingEmail);
	}

	private static Totals totals(Result result, Input input) {
		var packages = new LinkedHashMap<UUID, int[]>();
		var packageAmounts = new HashMap<UUID, BigDecimal>();
		int individual = 0;
		int children = 0;
		int functionFees = 0;
		BigDecimal groupAmount = BigDecimal.ZERO;
		BigDecimal functionAmount = BigDecimal.ZERO;
		BigDecimal packageAmount = BigDecimal.ZERO;
		BigDecimal discountAmount = BigDecimal.ZERO;
		for (FeeAssignment a : result.assignments()) {
			if (a.rule() == Rule.INDIVIDUAL) {
				individual++;
				children += a.child() ? 1 : 0;
			}
			for (Line l : a.lines()) {
				switch (l.kind()) {
					case GROUP_FEE -> groupAmount = groupAmount.add(l.amount());
					case FUNCTION_FEE -> {
						functionFees++;
						functionAmount = functionAmount.add(l.amount());
					}
					case PACKAGE -> {
						packages.computeIfAbsent(l.packageId(), k -> new int[1])[0]++;
						packageAmounts.merge(l.packageId(), l.amount(), BigDecimal::add);
						packageAmount = packageAmount.add(l.amount());
					}
					case LEADER_DISCOUNT -> discountAmount = discountAmount.add(l.amount());
				}
			}
		}
		var packageTotals = new ArrayList<PackageTotal>();
		for (FamilyPackage p : input.rules().packages()) {
			int[] count = packages.get(p.id());
			packageTotals.add(new PackageTotal(p.name(), count == null ? 0 : count[0],
					packageAmounts.getOrDefault(p.id(), BigDecimal.ZERO)));
		}
		return new Totals(packageTotals, individual, children, functionFees, groupAmount, functionAmount, packageAmount,
				discountAmount, result.total(), result.assignments().size());
	}

}
