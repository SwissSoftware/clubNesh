package ch.clubnesh.billing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import ch.clubnesh.billing.FeeCalculator.FamilyPackage;
import ch.clubnesh.billing.FeeCalculator.FeeAssignment;
import ch.clubnesh.billing.FeeCalculator.FeeMember;
import ch.clubnesh.billing.FeeCalculator.FunctionFee;
import ch.clubnesh.billing.FeeCalculator.GroupFee;
import ch.clubnesh.billing.FeeCalculator.Household;
import ch.clubnesh.billing.FeeCalculator.Input;
import ch.clubnesh.billing.FeeCalculator.LineKind;
import ch.clubnesh.billing.FeeCalculator.Membership;
import ch.clubnesh.billing.FeeCalculator.Result;
import ch.clubnesh.billing.FeeCalculator.ReviewReason;
import ch.clubnesh.billing.FeeCalculator.Rule;
import ch.clubnesh.billing.FeeCalculator.Rules;

/** Task 7.3: all scenarios of the spec membership-fees, from "Beitrag gemäss Gruppe" to "Fehlendes Geburtsdatum". */
class FeeCalculatorTest {

	static final LocalDate REFERENCE = LocalDate.of(2027, 1, 1);

	final GroupFee deciji = group("Deciji Ansambl", 200);
	final GroupFee pripremni = group("Pripremni Ansambl", 280);
	final GroupFee prvi = group("1. Ansambl", 360);
	final GroupFee rekreativni = group("Rekreativni Ansambl", 200);
	final GroupFee vorstand = new GroupFee(UUID.randomUUID(), "Vorstand", null);
	final GroupFee pasivni = group("Pasivni Clanovi", 100);
	final FunctionFee leader = new FunctionFee(UUID.randomUUID(), "Umetnicki Rukovodilac", new BigDecimal("100"), true);
	final FunctionFee president = new FunctionFee(UUID.randomUUID(), "Präsident(in)", null, false);
	final FamilyPackage package1 = new FamilyPackage(UUID.randomUUID(), "Familienpaket 1", new BigDecimal("400"), 1);
	final FamilyPackage package2 = new FamilyPackage(UUID.randomUUID(), "Familienpaket 2", new BigDecimal("600"), 2);

	final List<FeeMember> members = new ArrayList<>();
	final List<Household> households = new ArrayList<>();
	final List<Set<UUID>> suggestions = new ArrayList<>();

	Set<UUID> selected = Set.of(deciji.id(), pripremni.id(), prvi.id(), rekreativni.id());

	@Test
	void feeAccordingToGroup() {
		FeeMember adult = member("Ana", 35, in(prvi));

		Result r = calculate();

		assertThat(r.assignments()).singleElement().satisfies(a -> {
			assertThat(a.rule()).isEqualTo(Rule.INDIVIDUAL);
			assertThat(a.recipientMemberId()).isEqualTo(adult.id());
			assertThat(a.total()).isEqualByComparingTo("360");
			assertThat(a.lines()).extracting(l -> l.description()).containsExactly("1. Ansambl");
		});
	}

	@Test
	void memberInSeveralGroupsOwesEachFee() {
		member("Ana", 35, in(prvi), in(rekreativni));

		assertThat(calculate().assignments()).singleElement()
			.satisfies(a -> assertThat(a.total()).isEqualByComparingTo("560"));
	}

	@Test
	void groupWithoutFee() {
		selected = Set.of(deciji.id(), pripremni.id(), prvi.id(), rekreativni.id(), vorstand.id());
		member("Vera", 50, new Membership(vorstand.id(), president.id()));

		assertThat(calculate().assignments()).isEmpty();
	}

	@Test
	void leaderOfTwoGroups() {
		member("Lena", 40, new Membership(pripremni.id(), leader.id()), new Membership(prvi.id(), leader.id()));

		assertThat(calculate().assignments()).singleElement().satisfies(a -> {
			assertThat(a.total()).isEqualByComparingTo("100");
			assertThat(a.lines()).extracting(l -> l.description()).containsExactly("Leiterbeitrag");
		});
	}

	/** Scenario "Leiter tanzt in einer weiteren Gruppe" (task 7.6). */
	@Test
	void leaderDancingInAnotherGroupOnlyPaysLeaderFee() {
		FunctionFee trainer = new FunctionFee(UUID.randomUUID(), "Trainer", new BigDecimal("100"), true);
		functions.put(trainer.id(), trainer);
		member("Lena", 40, new Membership(pripremni.id(), trainer.id()), in(prvi));

		assertThat(calculate().assignments()).singleElement().satisfies(a -> {
			assertThat(a.total()).isEqualByComparingTo("100");
			assertThat(a.lines()).extracting(l -> l.description()).containsExactly("Leiterbeitrag");
		});
	}

	/** Scenario "Funktion ohne Leiterkennzeichen" (task 7.6). */
	@Test
	void functionWithoutLeaderFlagOnlyReplacesItsGroup() {
		GroupFee sponsoren = new GroupFee(UUID.randomUUID(), "Sponsoren", new BigDecimal("80"));
		FunctionFee sponsor = new FunctionFee(UUID.randomUUID(), "Sponsor", new BigDecimal("50"), false);
		groups.put(sponsoren.id(), sponsoren);
		functions.put(sponsor.id(), sponsor);
		selected = Set.of(prvi.id(), sponsoren.id());
		member("Sandro", 45, new Membership(sponsoren.id(), sponsor.id()), in(prvi));

		assertThat(calculate().assignments()).singleElement().satisfies(a -> {
			assertThat(a.total()).isEqualByComparingTo("410");
			assertThat(a.lines()).extracting(l -> l.description()).containsExactly("Beitrag Sponsor", "1. Ansambl");
		});
	}

	@Test
	void oneParentDances() {
		FeeMember mother = member("Mara", 40, in(rekreativni));
		FeeMember kid1 = member("Ena", 8, in(deciji));
		FeeMember kid2 = member("Ivo", 12, in(deciji));
		household(mother, mother, kid1, kid2);

		Result r = calculate();

		FeeAssignment a = r.assignments().getFirst();
		assertThat(r.assignments()).hasSize(1);
		assertThat(a.rule()).isEqualTo(Rule.PACKAGE);
		assertThat(a.recipientMemberId()).isEqualTo(mother.id());
		assertThat(a.total()).isEqualByComparingTo("400");
		assertThat(a.memberIds()).containsExactlyInAnyOrder(mother.id(), kid1.id(), kid2.id());
		assertThat(a.lines()).singleElement()
			.satisfies(l -> assertThat(l.description()).isEqualTo("Familienpaket 1 (Mara, Ivo, Ena)"));
	}

	@Test
	void bothParentsDance() {
		FeeMember mother = member("Mara", 40, in(prvi));
		FeeMember father = member("Milan", 42, in(prvi));
		FeeMember kid = member("Ena", 14, in(pripremni));
		household(mother, mother, father, kid);

		assertThat(calculate().assignments()).singleElement().satisfies(a -> {
			assertThat(a.total()).isEqualByComparingTo("600");
			assertThat(a.lines().getFirst().description()).startsWith("Familienpaket 2");
		});
	}

	@Test
	void furtherAdults() {
		FeeMember mother = member("Mara", 40, in(prvi));
		FeeMember father = member("Milan", 42, in(prvi));
		FeeMember grandmother = member("Olga", 68, in(rekreativni));
		FeeMember kid = member("Ena", 10, in(deciji));
		household(mother, mother, father, grandmother, kid);

		Result r = calculate();

		assertThat(r.assignments()).hasSize(2);
		FeeAssignment pkg = r.assignments().stream().filter(a -> a.rule() == Rule.PACKAGE).findFirst().orElseThrow();
		assertThat(pkg.total()).isEqualByComparingTo("600");
		// The adults with the higher fees are covered; the third pays her group fee on top.
		assertThat(pkg.memberIds()).containsExactlyInAnyOrder(mother.id(), father.id(), kid.id());
		FeeAssignment single = r.assignments().stream().filter(a -> a.rule() == Rule.INDIVIDUAL).findFirst()
			.orElseThrow();
		assertThat(single.memberIds()).containsExactly(grandmother.id());
		assertThat(single.total()).isEqualByComparingTo("200");
	}

	@Test
	void childOverTheAgeLimit() {
		FeeMember mother = member("Mara", 40, in(rekreativni));
		FeeMember teen = member("Ena", 17, in(prvi));
		household(mother, mother, teen);

		Result r = calculate();

		assertThat(r.assignments()).hasSize(2).allMatch(a -> a.rule() == Rule.INDIVIDUAL);
		assertThat(r.total()).isEqualByComparingTo("560");
	}

	@Test
	void ageCountsAtTheReferenceDate() {
		FeeMember mother = member("Mara", 40, in(rekreativni));
		// 16 on the reference date, 17 the day after.
		FeeMember kid = new FeeMember(UUID.randomUUID(), "Ena", "Muster", null, REFERENCE.minusYears(17).plusDays(1),
				false, List.of(in(pripremni)));
		members.add(kid);
		household(mother, mother, kid);

		assertThat(calculate().assignments()).singleElement().satisfies(a -> assertThat(a.rule()).isEqualTo(Rule.PACKAGE));
	}

	@Test
	void leaderWithChild() {
		FeeMember leaderMother = member("Lena", 38, new Membership(deciji.id(), leader.id()));
		FeeMember kid = member("Ena", 10, in(deciji));
		household(leaderMother, leaderMother, kid);

		assertThat(calculate().assignments()).singleElement().satisfies(a -> {
			assertThat(a.total()).isEqualByComparingTo("300");
			assertThat(a.lines()).extracting(l -> l.description())
				.containsExactly("Familienpaket 1 (Lena, Ena)", "Rabatt Leiter");
			assertThat(a.lines().get(1).amount()).isEqualByComparingTo("-100");
			assertThat(a.lines()).noneMatch(l -> l.kind() == LineKind.FUNCTION_FEE);
		});
	}

	@Test
	void leaderIsCoveredFirst() {
		FeeMember mother = member("Mara", 40, in(prvi), in(rekreativni));
		FeeMember father = member("Lazar", 42, new Membership(pripremni.id(), leader.id()));
		FeeMember kid = member("Ena", 10, in(deciji));
		household(mother, mother, father, kid);
		packageOnly(package1);

		Result r = calculate();

		FeeAssignment pkg = r.assignments().stream().filter(a -> a.rule() == Rule.PACKAGE).findFirst().orElseThrow();
		assertThat(pkg.memberIds()).contains(father.id()).doesNotContain(mother.id());
		assertThat(pkg.total()).isEqualByComparingTo("300");
	}

	@Test
	void siblingsWithoutDancingParents() {
		FeeMember mother = member("Mara", 40);
		FeeMember kid1 = member("Ena", 9, in(deciji));
		FeeMember kid2 = member("Ivo", 13, in(pripremni));
		household(mother, mother, kid1, kid2);

		Result r = calculate();

		assertThat(r.assignments()).hasSize(2).allMatch(a -> a.rule() == Rule.INDIVIDUAL && a.child());
		assertThat(r.assignments()).extracting(FeeAssignment::total)
			.usingElementComparator(BigDecimal::compareTo)
			.containsExactlyInAnyOrder(new BigDecimal("200"), new BigDecimal("280"));
	}

	@Test
	void missingBirthDate() {
		FeeMember adult = new FeeMember(UUID.randomUUID(), "Mara", "Muster", null, null, false, List.of(in(prvi)));
		members.add(adult);
		FeeMember kid = member("Ena", 9, in(deciji));
		household(adult, adult, kid);

		Result r = calculate();

		assertThat(r.reviews()).singleElement().satisfies(review -> {
			assertThat(review.reason()).isEqualTo(ReviewReason.BIRTH_DATE_MISSING);
			assertThat(review.householdId()).isNotNull();
			assertThat(review.memberIds()).containsExactly(adult.id());
		});
		assertThat(r.assignments()).hasSize(2).allMatch(a -> a.rule() == Rule.INDIVIDUAL);
	}

	@Test
	void unconfirmedSuggestionIsReviewed() {
		FeeMember mother = member("Mara", 40, in(prvi));
		FeeMember kid = member("Ena", 9, in(deciji));
		household(mother, mother, kid);
		suggestions.add(Set.of(mother.id(), kid.id()));

		Result r = calculate();

		assertThat(r.reviews()).singleElement()
			.satisfies(review -> assertThat(review.reason()).isEqualTo(ReviewReason.HOUSEHOLD_SUGGESTION));
		assertThat(r.assignments()).hasSize(2).allMatch(a -> a.rule() == Rule.INDIVIDUAL);
	}

	@Test
	void separateRunForPassiveMembers() {
		selected = Set.of(pasivni.id());
		member("Pia", 60, in(pasivni));
		member("Paul", 70, in(pasivni));
		FeeMember mother = member("Mara", 40, in(prvi));
		FeeMember kid = member("Ena", 9, in(deciji));
		household(mother, mother, kid);

		Result r = calculate();

		assertThat(r.assignments()).hasSize(2).allMatch(a -> a.rule() == Rule.INDIVIDUAL)
			.allSatisfy(a -> assertThat(a.total()).isEqualByComparingTo("100"));
	}

	@Test
	void leftMembersOweNothing() {
		members.add(new FeeMember(UUID.randomUUID(), "Lea", "Weg", null, LocalDate.of(1990, 1, 1), true,
				List.of(in(prvi))));

		assertThat(calculate().assignments()).isEmpty();
	}

	// ---------------------------------------------------------------- helpers

	List<FamilyPackage> packages = List.of(package1, package2);

	void packageOnly(FamilyPackage p) {
		packages = List.of(p);
	}

	final Map<UUID, GroupFee> groups = new HashMap<>(Map.of(deciji.id(), deciji, pripremni.id(), pripremni, prvi.id(),
			prvi, rekreativni.id(), rekreativni, vorstand.id(), vorstand, pasivni.id(), pasivni));
	final Map<UUID, FunctionFee> functions = new HashMap<>(Map.of(leader.id(), leader, president.id(), president));

	Result calculate() {
		return FeeCalculator.calculate(new Input(REFERENCE, selected, groups, functions, members, households,
				suggestions, new Rules(16, 18, new BigDecimal("100"), packages)));
	}

	FeeMember member(String first, int age, Membership... memberships) {
		var m = new FeeMember(UUID.randomUUID(), first, "Muster", null, REFERENCE.minusYears(age).minusMonths(2),
				false, List.of(memberships));
		members.add(m);
		return m;
	}

	void household(FeeMember recipient, FeeMember... inside) {
		households.add(new Household(UUID.randomUUID(), recipient.id(),
				java.util.Arrays.stream(inside).map(FeeMember::id).toList()));
	}

	static Membership in(GroupFee group) {
		return new Membership(group.id(), null);
	}

	static GroupFee group(String name, int fee) {
		return new GroupFee(UUID.randomUUID(), name, new BigDecimal(fee));
	}

}
