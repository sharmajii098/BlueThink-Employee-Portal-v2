package EmployeeManagementSystem.aiservice;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static EmployeeManagementSystem.aiservice.AiPrivacyGuard.Category.*;

class AiPrivacyGuardTest {

    private void detects(
            String input,
            AiPrivacyGuard.Category category) {

        assertTrue(
                AiPrivacyGuard.inspect(input).contains(category),
                "Expected sensitive-data category: " + category);
    }

    @Test
    void passwordDetected() {

        detects("password: SyntheticPassword123",
                CREDENTIAL);
    }

    @Test
    void pinDetected() {

        detects("PIN=123456", CREDENTIAL);
    }

    @Test
    void otpDetected() {

        detects("OTP is 123456", CREDENTIAL);
    }

    @Test
    void groqKeyDetected() {

        detects("gsk_" + "X".repeat(32), API_KEY);
    }

    @Test
    void jinaKeyDetected() {

        detects("jina_" + "X".repeat(32), API_KEY);
    }

    @Test
    void genericApiKeyDetected() {

        detects("api_key=syntheticExampleKey",
                API_KEY);
    }

    @Test
    void bearerTokenDetected() {

        detects("Bearer syntheticExampleToken123",
                AUTH_TOKEN);
    }

    @Test
    void jwtDetected() {

        detects("eyJsyntheticHeader.payload.signature",
                AUTH_TOKEN);
    }

    @Test
    void refreshTokenDetected() {

        detects("refresh_token=syntheticToken123",
                AUTH_TOKEN);
    }

    @Test
    void privateKeyDetected() {

        detects("-----BEGIN RSA PRIVATE KEY-----",
                PRIVATE_KEY);
    }

    @Test
    void emailDetected() {

        detects("employee@example.invalid",
                EMAIL_ADDRESS);
    }

    @Test
    void phoneNumberDetected() {

        detects("+91 90000 00000", PHONE_NUMBER);
    }

    @Test
    void aadhaarPatternDetected() {

        detects("Aadhaar: 2345 0000 0000",
                AADHAAR_NUMBER);
    }

    @Test
    void panPatternDetected() {

        detects("PAN: ABCDE0000Z", PAN_NUMBER);
    }

    @Test
    void bankAccountDetected() {

        detects("Bank account number: 000123456789",
                BANK_ACCOUNT);
    }

    @Test
    void paymentCardDetected() {

        // Public payment-system test number.
        detects("4111 1111 1111 1111",
                PAYMENT_CARD);
    }

    @Test
    void fullWidthCharactersNormalized() {

        detects(
            "\uFF50\uFF41\uFF53\uFF53\uFF57\uFF4F\uFF52\uFF44"
            + ": SyntheticPassword123",
            CREDENTIAL);
    }

    @Test
    void invisibleCharactersRemoved() {

        detects(
                "pass\u200Bword: SyntheticPassword123",
                CREDENTIAL);
    }

    @Test
    void unicodeDigitsNormalized() {

        detects(
                "PIN: \u0967\u0968\u0969\u096A",
                CREDENTIAL);
    }

    @Test
    void safeGeneralQuestionsAccepted() {

        for (String question : List.of(
                "How can I apply for leave?",
                "How many paid leaves are available?",
                "How do I submit a timesheet?",
                "How do I reset my password?",
                "What is the salary policy?",
                "How do I update bank account details?",
                "The office opens at 9 AM.",
                "The policy allows 12 days per year.",
                "Leave request date is 2026-12-01.")) {

            assertTrue(
                    AiPrivacyGuard.inspect(question)
                        .isEmpty());

            assertDoesNotThrow(
                    () -> AiPrivacyGuard.requireSafe(question));
        }
    }

    @Test
    void multipleCategoriesDetected() {

        var findings = AiPrivacyGuard.inspect(
                "password=Example123 "
                + "employee@example.invalid "
                + "gsk_" + "X".repeat(32));

        assertTrue(findings.contains(CREDENTIAL));
        assertTrue(findings.contains(EMAIL_ADDRESS));
        assertTrue(findings.contains(API_KEY));
    }

    @Test
    void emptyContentRejected() {

        for (String text :
                java.util.Arrays.asList(null, "", " ")) {

            ResponseStatusException failure = assertThrows(
                    ResponseStatusException.class,
                    () -> AiPrivacyGuard.requireSafe(text));

            assertEquals(
                    HttpStatus.BAD_REQUEST,
                    failure.getStatusCode());
        }
    }

    @Test
    void sensitiveContentRejectedWithoutValueDisclosure() {

        String value = "SyntheticConfidentialPassword123";

        ResponseStatusException failure = assertThrows(
                ResponseStatusException.class,
                () -> AiPrivacyGuard.requireSafe(
                    "password: " + value));

        assertEquals(
                HttpStatus.BAD_REQUEST,
                failure.getStatusCode());

        assertFalse(failure.getMessage().contains(value));

        assertEquals(
                "Sensitive information is not permitted in external AI requests.",
                failure.getReason());
    }

    @Test
    void excessiveInspectionLengthRejected() {

        ResponseStatusException failure = assertThrows(
                ResponseStatusException.class,
                () -> AiPrivacyGuard.inspect(
                    "a".repeat(200001)));

        assertEquals(
                HttpStatus.PAYLOAD_TOO_LARGE,
                failure.getStatusCode());
    }

    @Test
    void cardChecksumValidated() {

        assertTrue(
                AiPrivacyGuard.luhnValid(
                    "4111111111111111"));

        assertFalse(
                AiPrivacyGuard.luhnValid(
                    "4111111111111112"));

        assertFalse(
                AiPrivacyGuard.luhnValid(
                    "0000000000000000"));
    }

    @Test
    void ordinaryDatesAndQuantitiesRemainAllowed() {

        assertTrue(
                AiPrivacyGuard.inspect(
                    "2026-12-01: 8 hours, 2 days, 10 leaves, "
                    + "30 minutes, 1024 dimensions.")
                        .isEmpty());
    }
}