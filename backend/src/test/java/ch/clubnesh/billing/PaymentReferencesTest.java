package ch.clubnesh.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Task 8.2: QR reference (modulo 10 recursive) and creditor reference (modulo 97). */
class PaymentReferencesTest {

	@Test
	void sixExampleQrReference() {
		// Example of the SIX implementation guidelines for the QR bill.
		assertThat(PaymentReferences.mod10Recursive("21000000000313947143000901")).isEqualTo(7);
		assertThat(PaymentReferences.isValidQrReference("210000000003139471430009017")).isTrue();
		assertThat(PaymentReferences.isValidQrReference("21 00000 00003 13947 14300 09017")).isTrue();
		assertThat(PaymentReferences.isValidQrReference("210000000003139471430009018")).isFalse();
	}

	@Test
	void qrReferenceWithPrefixMarkerAndNumber() {
		String reference = PaymentReferences.qrReference("123456", 1100);
		assertThat(reference).hasSize(27)
			.startsWith("1234567")
			.isEqualTo("12345670000000000000001100" + PaymentReferences.mod10Recursive("12345670000000000000001100"));
		assertThat(PaymentReferences.isValidQrReference(reference)).isTrue();
		assertThat(PaymentReferences.isClubNeshReference(reference, "123456")).isTrue();

		// Without prefix the reference starts with the marker.
		assertThat(PaymentReferences.qrReference("", 1)).startsWith("7").hasSize(27);
		assertThatThrownBy(() -> PaymentReferences.qrReference("12a", 1)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void clubdeskReferenceWithTheSamePrefixIsNotAClubNeshReference() {
		String prefix = "123456";
		// Clubdesk numbers its references after the same bank prefix, without ClubNesh's marker.
		String body = prefix + "0000000000000000001018";
		String clubdesk = body.substring(0, 26) + PaymentReferences.mod10Recursive(body.substring(0, 26));
		assertThat(PaymentReferences.isValidQrReference(clubdesk)).isTrue();
		assertThat(PaymentReferences.isClubNeshReference(clubdesk, prefix)).isFalse();
		for (long n = 1; n <= 5000; n++) {
			assertThat(PaymentReferences.qrReference(prefix, n)).isNotEqualTo(clubdesk);
		}
	}

	@Test
	void creditorReference() {
		// Example of ISO 11649.
		assertThat(PaymentReferences.creditorReference(539007547034L)).isEqualTo("RF18539007547034");
		assertThat(PaymentReferences.isValidCreditorReference("RF18 5390 0754 7034")).isTrue();
		assertThat(PaymentReferences.isValidCreditorReference("RF19539007547034")).isFalse();
		String ref = PaymentReferences.creditorReference(1100);
		assertThat(PaymentReferences.isValidCreditorReference(ref)).isTrue();
		assertThat(ref).endsWith("1100");
	}

}
