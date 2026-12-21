package EmployeeManagementSystem.faceattendance;

import java.time.Instant;
import java.util.Objects;

/** One-time challenge secret. Never log it, store it, or use it as face evidence. */
public record FacePunchChallengeTicket(String token, FacePunchAction action, Instant expiresAt) {
    public FacePunchChallengeTicket {
        Objects.requireNonNull(token, "token");
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(expiresAt, "expiresAt");
    }
}