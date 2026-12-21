package ch.clubnesh.billing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Fee calculation as a pure function (spec membership-fees, design decision 11). The preview and the invoice run call
 * the same {@link #calculate} with data loaded beforehand; it never touches the database and is deterministic.
 * <ol>
 * <li>Liable members: in at least one selected group with a fee, or with a function there that has a fee.</li>
 * <li>Children (age ≤ child limit at the reference date), adults (≥ adult limit) and others; without birth date a
 * member cannot be classified.</li>
 * <li>Per household with at least one liable child and one liable adult: the package with the most adults that still
 * fit. It covers all children and as many adults as it allows, leaders first; one discount line per covered
 * leader.</li>
 * <li>Everybody else pays individually: each function fee once. A leader function with a fee replaces all group fees
 * in the selected groups, also of groups where the member dances without a function; any other fee function only
 * replaces the fee of its own group.</li>
 * </ol>
 */
public final class FeeCalculator {

	private FeeCalculator() {
	}

	// ---------------------------------------------------------------- input

	public record GroupFee(UUID id, String name, BigDecimal annualFee) {
	}

	public record FunctionFee(UUID id, String name, BigDecimal fee, boolean leader) {
	}

	public record Membership(UUID groupId, UUID functionId) {
	}

	/** A member with his group memberships valid at the reference date (all groups, the calculator filters). */
	public record FeeMember(UUID id, String firstName, String lastName, String company, LocalDate birthDate,
			boolean left, List<Membership> memberships) {

		public String displayName() {
			String name = ((firstName == null ? "" : firstName) + " " + (lastName == null ? "" : lastName)).trim();
			return name.isEmpty() ? Objects.requireNonNullElse(company, "") : name;
		}

	}

	public record Household(UUID id, UUID recipientMemberId, List<UUID> memberIds) {
	}

	public record FamilyPackage(UUID id, String name, BigDecimal amount, int adults) {
	}

	public record Rules(int childMaxAge, int adultMinAge, BigDecimal leaderDiscount, List<FamilyPackage> packages) {
	}

	/**
	 * Everything the calculation needs. {@code pendingSuggestions} are pairs of members with an unconfirmed household
	 * suggestion.
	 */
	public record Input(LocalDate referenceDate, Set<UUID> selectedGroups, Map<UUID, GroupFee> groups,
			Map<UUID, FunctionFee> functions, List<FeeMember> members, List<Household> households,
			List<Set<UUID>> pendingSuggestions, Rules rules) {
	}

	// ---------------------------------------------------------------- output

	public enum LineKind {
		GROUP_FEE, FUNCTION_FEE, PACKAGE, LEADER_DISCOUNT
	}

	/** One invoice position; {@code memberIds} are the members it is for. */
	public record Line(LineKind kind, String description, BigDecimal amount, List<UUID> memberIds, UUID groupId,
			UUID functionId, UUID packageId) {
	}

	public enum Rule {
		/** Family package for a household. */
		PACKAGE,
		/** Fees of a single member. */
		INDIVIDUAL
	}

	/**
	 * Fees for one recipient: a household with a package, or a single member. {@code recipientMemberId} is the
	 * household's recipient or the member himself.
	 */
	public record FeeAssignment(Rule rule, UUID householdId, UUID recipientMemberId, List<UUID> memberIds,
			List<Line> lines, BigDecimal total, boolean child) {
	}

	public enum ReviewReason {
		BIRTH_DATE_MISSING, HOUSEHOLD_SUGGESTION
	}

	/** A case to check ("zu prüfen"); its members are calculated individually until it is resolved. */
	public record Review(ReviewReason reason, UUID householdId, List<UUID> memberIds) {
	}

	public record Result(List<FeeAssignment> assignments, List<Review> reviews) {

		public BigDecimal total() {
			return assignments.stream().map(FeeAssignment::total).reduce(BigDecimal.ZERO, BigDecimal::add);
		}

	}

	// ---------------------------------------------------------------- calculation

	/**
	 * Individual fees of one member: function fees once each; group fees only without a leader fee and only for groups
	 * where he has no fee function.
	 */
	private record Liability(FeeMember member, List<Line> lines, boolean leader) {

		BigDecimal total() {
			return lines.stream().map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
		}

	}

	private enum Age {
		CHILD, ADULT, OTHER, UNKNOWN
	}

	public static Result calculate(Input in) {
		var liabilities = new LinkedHashMap<UUID, Liability>();
		for (FeeMember m : in.members()) {
			Liability l = liability(in, m);
			if (l != null) {
				liabilities.put(m.id(), l);
			}
		}
		var assignments = new ArrayList<FeeAssignment>();
		var reviews = new ArrayList<Review>();
		var handled = new HashSet<UUID>();

		// Members of unconfirmed suggestions are calculated individually.
		var suggested = new HashSet<UUID>();
		for (Set<UUID> pair : in.pendingSuggestions()) {
			List<UUID> liable = pair.stream().filter(liabilities::containsKey).sorted().toList();
			if (!liable.isEmpty()) {
				suggested.addAll(pair);
				reviews.add(new Review(ReviewReason.HOUSEHOLD_SUGGESTION, null, liable));
			}
		}

		for (Household h : in.households()) {
			List<Liability> liable = h.memberIds().stream().filter(id -> !suggested.contains(id))
				.map(liabilities::get).filter(Objects::nonNull).toList();
			if (liable.size() < 2) {
				continue;
			}
			var children = new ArrayList<Liability>();
			var adults = new ArrayList<Liability>();
			var unknown = new ArrayList<Liability>();
			for (Liability l : liable) {
				switch (age(l.member(), in)) {
					case CHILD -> children.add(l);
					case ADULT -> adults.add(l);
					case UNKNOWN -> unknown.add(l);
					case OTHER -> {
						// pays individually
					}
				}
			}
			if (!unknown.isEmpty()) {
				// Could be a child or an adult: no package until the birth date is known.
				reviews.add(new Review(ReviewReason.BIRTH_DATE_MISSING, h.id(),
						unknown.stream().map(l -> l.member().id()).toList()));
				continue;
			}
			if (children.isEmpty() || adults.isEmpty()) {
				continue;
			}
			FamilyPackage pkg = in.rules().packages().stream().filter(p -> p.adults() <= adults.size())
				.max(Comparator.comparingInt(FamilyPackage::adults)).orElse(null);
			if (pkg == null) {
				continue;
			}
			// Leaders first so their discount applies, then the adults with the highest individual fees.
			List<Liability> covered = adults.stream()
				.sorted(Comparator.comparing(Liability::leader).reversed()
					.thenComparing(Comparator.comparing(Liability::total).reversed())
					.thenComparing(l -> l.member().id()))
				.limit(pkg.adults())
				.toList();
			var members = new ArrayList<Liability>(covered);
			members.addAll(children);
			members.sort(Comparator.comparing((Liability l) -> l.member().birthDate()).thenComparing(l -> l.member().id()));
			List<UUID> ids = members.stream().map(l -> l.member().id()).toList();
			String firstNames = members.stream().map(l -> firstNameOrName(l.member()))
				.collect(Collectors.joining(", "));
			var lines = new ArrayList<Line>();
			lines.add(new Line(LineKind.PACKAGE, pkg.name() + " (" + firstNames + ")", pkg.amount(), ids, null, null,
					pkg.id()));
			BigDecimal discount = in.rules().leaderDiscount();
			if (discount != null && discount.signum() > 0) {
				for (Liability l : covered) {
					if (l.leader()) {
						lines.add(new Line(LineKind.LEADER_DISCOUNT, "Rabatt Leiter", discount.negate(),
								List.of(l.member().id()), null, null, pkg.id()));
					}
				}
			}
			UUID recipient = h.recipientMemberId() != null ? h.recipientMemberId() : covered.getFirst().member().id();
			assignments.add(new FeeAssignment(Rule.PACKAGE, h.id(), recipient, ids, List.copyOf(lines), sum(lines),
					false));
			handled.addAll(ids);
		}

		for (Liability l : liabilities.values()) {
			if (handled.contains(l.member().id())) {
				continue;
			}
			UUID household = in.households().stream().filter(h -> h.memberIds().contains(l.member().id()))
				.map(Household::id).findFirst().orElse(null);
			assignments.add(new FeeAssignment(Rule.INDIVIDUAL, household, l.member().id(), List.of(l.member().id()),
					l.lines(), l.total(), age(l.member(), in) == Age.CHILD));
		}
		return new Result(List.copyOf(assignments), List.copyOf(reviews));
	}

	/**
	 * Null if the member owes nothing in the selected groups. A leader function with a fee replaces every group fee
	 * (leaders only pay the leader fee); other fee functions replace the fee of the group they are held in.
	 */
	private static Liability liability(Input in, FeeMember m) {
		if (m.left()) {
			return null;
		}
		var lines = new ArrayList<Line>();
		var feeFunctions = new LinkedHashSet<UUID>();
		boolean leader = false;
		boolean leaderFee = false;
		var selected = m.memberships().stream().filter(ms -> in.selectedGroups().contains(ms.groupId()))
			.sorted(Comparator.comparing((Membership ms) -> name(in, ms.groupId())).thenComparing(Membership::groupId))
			.toList();
		for (Membership ms : selected) {
			FunctionFee f = ms.functionId() == null ? null : in.functions().get(ms.functionId());
			if (f != null && f.leader()) {
				leader = true;
			}
			if (f != null && positive(f.fee())) {
				feeFunctions.add(f.id());
				leaderFee |= f.leader();
			}
		}
		for (UUID fid : feeFunctions) {
			FunctionFee f = in.functions().get(fid);
			lines.add(new Line(LineKind.FUNCTION_FEE, f.leader() ? "Leiterbeitrag" : "Beitrag " + f.name(), f.fee(),
					List.of(m.id()), null, f.id(), null));
		}
		var seenGroups = new HashSet<UUID>();
		for (Membership ms : selected) {
			GroupFee g = in.groups().get(ms.groupId());
			boolean replaced = leaderFee || ms.functionId() != null && feeFunctions.contains(ms.functionId());
			if (g != null && positive(g.annualFee()) && !replaced && seenGroups.add(g.id())) {
				lines.add(new Line(LineKind.GROUP_FEE, g.name(), g.annualFee(), List.of(m.id()), g.id(), null, null));
			}
		}
		if (lines.isEmpty()) {
			return null;
		}
		return new Liability(m, List.copyOf(lines), leader);
	}

	private static Age age(FeeMember m, Input in) {
		if (m.birthDate() == null) {
			return Age.UNKNOWN;
		}
		int years = Period.between(m.birthDate(), in.referenceDate()).getYears();
		if (years <= in.rules().childMaxAge()) {
			return Age.CHILD;
		}
		return years >= in.rules().adultMinAge() ? Age.ADULT : Age.OTHER;
	}

	private static String name(Input in, UUID groupId) {
		GroupFee g = in.groups().get(groupId);
		return g == null ? "" : g.name().toLowerCase();
	}

	private static String firstNameOrName(FeeMember m) {
		return m.firstName() == null || m.firstName().isBlank() ? m.displayName() : m.firstName().trim();
	}

	private static boolean positive(BigDecimal amount) {
		return amount != null && amount.signum() > 0;
	}

	private static BigDecimal sum(List<Line> lines) {
		return lines.stream().map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	/** Count of assignments per package name, e.g. for the preview's totals. */
	public static Map<String, Integer> packageCounts(Result result, List<FamilyPackage> packages) {
		var byId = new HashMap<UUID, String>();
		packages.forEach(p -> byId.put(p.id(), p.name()));
		var counts = new LinkedHashMap<String, Integer>();
		for (FeeAssignment a : result.assignments()) {
			a.lines().stream().filter(l -> l.kind() == LineKind.PACKAGE)
				.forEach(l -> counts.merge(byId.getOrDefault(l.packageId(), l.description()), 1, Integer::sum));
		}
		return counts;
	}

}
