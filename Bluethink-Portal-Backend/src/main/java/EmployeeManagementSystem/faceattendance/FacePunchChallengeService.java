package EmployeeManagementSystem.faceattendance;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;

/**
 * INTERNAL, disabled-by-default single-use challenge primitive.
 * DO NOT expose this service to an untrusted client or call it to approve
 * attendance. Consuming a token alone does NOT prove face identity or liveness.
 * A future authorized server flow must check PAD, identity matching, and
 * challenge action before granting an attendance decision.
 * Needs rate limits, cleanup/retention policy and live DB integration tests.
 */
@Service
@ConditionalOnProperty(prefix = "bluethink.face-attendance", name = "challenges-enabled",
        havingValue = "true", matchIfMissing = false)
public class FacePunchChallengeService {
    static final Duration TTL = Duration.ofSeconds(90);
    private static final int NONCE_BYTES = 32;
    private static final String TOKEN_PATTERN = "[A-Za-z0-9_-]{43}";

    private final FacePunchChallengeRepository repository;
    private final Clock clock;
    private final SecureRandom random;

    @Autowired
    public FacePunchChallengeService(FacePunchChallengeRepository repository) {
        this(repository, Clock.systemUTC(), new SecureRandom());
    }

    // Deterministic time dependency for isolated unit tests; no Spring context.
    FacePunchChallengeService(FacePunchChallengeRepository repository,
                              Clock clock, SecureRandom random) {
        this.repository = Objects.requireNonNull(repository);
        this.clock = Objects.requireNonNull(clock);
        this.random = Objects.requireNonNull(random);
    }

    @Transactional
    public FacePunchChallengeTicket issueForSelf(Long authenticatedEmployeeId,
                                                 long targetEmployeeId,
                                                 FacePunchAction action) {
        requireSelf(authenticatedEmployeeId, targetEmployeeId);
        Objects.requireNonNull(action, "action");
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        String token;
        try { token = Base64.getUrlEncoder().withoutPadding().encodeToString(nonce); }
        finally { Arrays.fill(nonce, (byte) 0); }
        Instant now = clock.instant();
        Instant expiresAt = now.plus(TTL);
        repository.save(new FacePunchChallenge(targetEmployeeId, action,
                digest(targetEmployeeId, action, token), now, expiresAt));
        return new FacePunchChallengeTicket(token, action, expiresAt);
    }

    /**
     * Marks a matching token used if and only if the database update affects 1 row.
     * This is a replay-control primitive ONLY, not an attendance approval.
     */
    @Transactional
    public boolean consumeForSelf(Long authenticatedEmployeeId, long targetEmployeeId,
                                  FacePunchAction action, String token) {
        requireSelf(authenticatedEmployeeId, targetEmployeeId);
        Objects.requireNonNull(action, "action");
        if (token == null || !token.matches(TOKEN_PATTERN)) return false;
        return repository.consumeOnce(targetEmployeeId, action,
                digest(targetEmployeeId, action, token), clock.instant()) == 1;
    }

    private static String digest(long employeeId, FacePunchAction action, String token) {
        String material = "BLUETHINK_PUNCH_CHALLENGE_V1:" + employeeId + ":" +
                action.name() + ":" + token;
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(material.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA256_UNAVAILABLE", e);
        }
    }

    private static void requireSelf(Long authenticatedEmployeeId, long targetEmployeeId) {
        if (authenticatedEmployeeId == null || targetEmployeeId <= 0 ||
                authenticatedEmployeeId.longValue() != targetEmployeeId) {
            throw new SecurityException("FACE_CHALLENGE_EMPLOYEE_MISMATCH");
        }
    }
}