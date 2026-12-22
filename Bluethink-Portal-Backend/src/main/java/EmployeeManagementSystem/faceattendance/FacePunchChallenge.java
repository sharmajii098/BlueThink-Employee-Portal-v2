package EmployeeManagementSystem.faceattendance;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.Objects;

/**
 * Stores only a SHA-256 digest of a random challenge token, NEVER the token.
 * The entity declaration does not create a schema in this phase.
 */
@Entity
@Table(name = "face_punch_challenges", indexes = {
    @Index(name = "ix_face_challenges_employee_action", columnList = "employee_id, action"),
    @Index(name = "ix_face_challenges_expiry", columnList = "expires_at")
})
public class FacePunchChallenge {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private Long employeeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, updatable = false, length = 16)
    private FacePunchAction action;

    @Column(name = "token_digest", nullable = false, updatable = false, unique = true, length = 64)
    private String tokenDigest;

    @Column(name = "issued_at", nullable = false, updatable = false)
    private Instant issuedAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    protected FacePunchChallenge() { }

    public FacePunchChallenge(long employeeId, FacePunchAction action, String digest,
                              Instant issuedAt, Instant expiresAt) {
        if (employeeId <= 0) throw new IllegalArgumentException("INVALID_EMPLOYEE_ID");
        this.employeeId = employeeId;
        this.action = Objects.requireNonNull(action, "action");
        if (digest == null || !digest.matches("[a-f0-9]{64}"))
            throw new IllegalArgumentException("INVALID_CHALLENGE_DIGEST");
        this.tokenDigest = digest;
        this.issuedAt = Objects.requireNonNull(issuedAt, "issuedAt");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
        if (!expiresAt.isAfter(issuedAt)) throw new IllegalArgumentException("INVALID_EXPIRY");
    }

    public Long getId() { return id; }
    public Long getEmployeeId() { return employeeId; }
    public FacePunchAction getAction() { return action; }
    public String getTokenDigest() { return tokenDigest; }
    public Instant getIssuedAt() { return issuedAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getConsumedAt() { return consumedAt; }
}