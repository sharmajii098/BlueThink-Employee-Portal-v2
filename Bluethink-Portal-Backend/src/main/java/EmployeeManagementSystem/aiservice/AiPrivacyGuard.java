package EmployeeManagementSystem.aiservice;

import java.text.Normalizer;
import java.util.EnumSet;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class AiPrivacyGuard {

    public static final class PrivacyRejectedException
            extends ResponseStatusException {

        public PrivacyRejectedException(
                HttpStatus status, String message) {
            super(status,message);
        }
    }

    public enum Category {

        CREDENTIAL,
        API_KEY,
        AUTH_TOKEN,
        PRIVATE_KEY,
        EMAIL_ADDRESS,
        PHONE_NUMBER,
        AADHAAR_NUMBER,
        PAN_NUMBER,
        BANK_ACCOUNT,
        PAYMENT_CARD
    }

    private static final int MAX_INSPECTION_LENGTH = 200000;

    private static final Pattern CREDENTIAL = Pattern.compile(
            "(?i)\\b(?:password|passwd|pwd|passphrase|pin|otp)"
            + "\\s*(?:[:=]|\\bis\\b)\\s*[^\\s,;]{3,}");

    private static final Pattern API_KEY = Pattern.compile(
            "(?i)(?:\\b(?:gsk_|jina_|sk-|ghp_|github_pat_)"
            + "[A-Za-z0-9_-]{12,}"
            + "|\\b(?:api[_ -]?key|client[_ -]?secret)"
            + "\\s*[:=]\\s*[^\\s,;]{8,})");

    private static final Pattern AUTH_TOKEN = Pattern.compile(
            "(?i)(?:\\bBearer\\s+[A-Za-z0-9._~+/=-]{12,}"
            + "|\\beyJ[A-Za-z0-9_-]+\\."
            + "[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+"
            + "|\\b(?:access[_ -]?token|refresh[_ -]?token)"
            + "\\s*[:=]\\s*[^\\s,;]{8,})");

    private static final Pattern PRIVATE_KEY = Pattern.compile(
            "-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY-----");

    private static final Pattern EMAIL = Pattern.compile(
            "(?iu)[\\p{L}\\p{N}._%+\\-]+"
            + "@[\\p{L}\\p{N}.\\-]+\\.[\\p{L}]{2,}");

    private static final Pattern PHONE = Pattern.compile(
            "(?<!\\d)(?:\\+?91[ -]?)?"
            + "[6-9]\\d{4}[ -]?\\d{5}(?!\\d)");

    private static final Pattern AADHAAR = Pattern.compile(
            "(?<!\\d)[2-9]\\d{3}[ -]?"
            + "\\d{4}[ -]?\\d{4}(?!\\d)");

    private static final Pattern PAN = Pattern.compile(
            "(?i)(?<![A-Z0-9])[A-Z]{5}\\d{4}[A-Z]"
            + "(?![A-Z0-9])");

    private static final Pattern BANK = Pattern.compile(
            "(?i)\\b(?:bank\\s+account"
            + "|account\\s+(?:number|no\\.?))"
            + "\\s*(?:(?:number|no\\.?)\\s*)?"
            + "(?:[:=]|\\bis\\b)?\\s*"
            + "(?:\\d[ -]?){8,18}(?!\\d)");

    private static final Pattern CARD = Pattern.compile(
            "(?<!\\d)(?:\\d[ -]?){12,18}\\d(?!\\d)");

    private AiPrivacyGuard() {
    }

    public static Set<Category> inspect(String input) {

        if (input == null || input.isBlank()) {
            return Set.of();
        }

        if (input.length() > MAX_INSPECTION_LENGTH) {

            throw new PrivacyRejectedException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "Content exceeds the AI inspection limit.");
        }

        String text = Normalizer.normalize(
                input, Normalizer.Form.NFKC);

        text = text.replaceAll("\\p{Cf}", "");

        StringBuilder normalized = new StringBuilder();

        text.codePoints().forEach(codePoint -> {

            int digit = Character.digit(codePoint, 10);

            if (digit >= 0 && Character.isDigit(codePoint)) {

                normalized.append((char)('0' + digit));

            } else {

                normalized.appendCodePoint(codePoint);
            }
        });

        text = normalized.toString();

        if (text.length() > MAX_INSPECTION_LENGTH) {

            throw new PrivacyRejectedException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "Content exceeds the AI inspection limit.");
        }

        EnumSet<Category> findings =
                EnumSet.noneOf(Category.class);

        detect(CREDENTIAL, text,
                Category.CREDENTIAL, findings);

        detect(API_KEY, text,
                Category.API_KEY, findings);

        detect(AUTH_TOKEN, text,
                Category.AUTH_TOKEN, findings);

        detect(PRIVATE_KEY, text,
                Category.PRIVATE_KEY, findings);

        detect(EMAIL, text,
                Category.EMAIL_ADDRESS, findings);

        detect(PHONE, text,
                Category.PHONE_NUMBER, findings);

        detect(AADHAAR, text,
                Category.AADHAAR_NUMBER, findings);

        detect(PAN, text,
                Category.PAN_NUMBER, findings);

        detect(BANK, text,
                Category.BANK_ACCOUNT, findings);

        Matcher cards = CARD.matcher(text);

        while (cards.find()) {

            String digits = cards.group()
                    .replaceAll("[^0-9]", "");

            if (digits.length() >= 13
                    && digits.length() <= 19
                    && luhnValid(digits)) {

                findings.add(Category.PAYMENT_CARD);
            }
        }

        return Set.copyOf(findings);
    }

    private static void detect(
            Pattern pattern,
            String text,
            Category category,
            EnumSet<Category> findings) {

        if (pattern.matcher(text).find()) {
            findings.add(category);
        }
    }

    /**
     * For attached files: hides passwords, keys, contact details, Aadhaar, PAN, bank and card numbers
     * so the rest of the document can still be used. Callers must still check inspect() afterwards.
     */
    public static String mask(String input) {
        if (input == null || input.isEmpty()) return input == null ? "" : input;
        String text = Normalizer.normalize(input, Normalizer.Form.NFKC).replaceAll("\\p{Cf}", "");
        StringBuilder normalized = new StringBuilder();
        text.codePoints().forEach(codePoint -> {
            int digit = Character.digit(codePoint, 10);
            if (digit >= 0 && Character.isDigit(codePoint)) normalized.append((char) ('0' + digit));
            else normalized.appendCodePoint(codePoint);
        });
        text = normalized.toString();
        for (Pattern pattern : new Pattern[]{PRIVATE_KEY, CREDENTIAL, API_KEY, AUTH_TOKEN, BANK, CARD, AADHAAR, PAN, EMAIL, PHONE}) {
            text = pattern.matcher(text).replaceAll("[hidden]");
        }
        return text;
    }

    public static void requireSafe(String input) {

        if (input == null || input.isBlank()) {

            throw new PrivacyRejectedException(
                    HttpStatus.BAD_REQUEST,
                    "AI content must not be empty.");
        }

        if (!inspect(input).isEmpty()) {

            // Never include the input, matched values,
            // or sensitive fragments in errors or logs.
            throw new PrivacyRejectedException(
                    HttpStatus.BAD_REQUEST,
                    "Sensitive information is not permitted in external AI requests.");
        }
    }

    static boolean luhnValid(String digits) {

        int total = 0;
        boolean doubleDigit = false;

        for (int i = digits.length() - 1; i >= 0; i--) {

            int value = digits.charAt(i) - '0';

            if (value < 0 || value > 9) {
                return false;
            }

            if (doubleDigit) {

                value *= 2;

                if (value > 9) {
                    value -= 9;
                }
            }

            total += value;
            doubleDigit = !doubleDigit;
        }

        return total > 0 && total % 10 == 0;
    }
}