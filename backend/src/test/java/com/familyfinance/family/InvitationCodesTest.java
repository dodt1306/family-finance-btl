package com.familyfinance.family;

import com.familyfinance.service.family.InvitationCodes;
import org.junit.jupiter.api.Test;

import java.security.SecureRandom;

import static org.assertj.core.api.Assertions.assertThat;

/** 010 T063: mã mời (research R8, FR-023). */
class InvitationCodesTest {

    @Test
    void generatedCodesUseUnambiguousAlphabet() {
        SecureRandom random = new SecureRandom();
        for (int i = 0; i < 10_000; i++) {
            String code = InvitationCodes.generate(random);
            assertThat(code).matches("^[A-HJ-KM-NP-Z2-9]{8}$");
            assertThat(InvitationCodes.isValid(code)).isTrue();
        }
    }

    @Test
    void normalizeAcceptsLowercaseSpacesAndDashes() {
        assertThat(InvitationCodes.normalize(" abcd-efgh ")).isEqualTo("ABCDEFGH");
        assertThat(InvitationCodes.normalize("k7mp q2xa")).isEqualTo("K7MPQ2XA");
    }

    @Test
    void ambiguousCharactersAndWrongLengthAreInvalid() {
        assertThat(InvitationCodes.isValid("ABCDEFG0")).isFalse();
        assertThat(InvitationCodes.isValid("ABCDEFGO")).isFalse();
        assertThat(InvitationCodes.isValid("ABCDEFG1")).isFalse();
        assertThat(InvitationCodes.isValid("ABCDEFGI")).isFalse();
        assertThat(InvitationCodes.isValid("ABCDEFGL")).isFalse();
        assertThat(InvitationCodes.isValid("ABCDEFG")).isFalse();
        assertThat(InvitationCodes.isValid("ABCDEFGHJ")).isFalse();
        assertThat(InvitationCodes.isValid("ABCDEFGH")).isTrue();
    }
}
