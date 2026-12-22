package EmployeeManagementSystem.faceattendance;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FacePunchChallengeServiceTest {
    @Mock FacePunchChallengeRepository repository;
    private static final Instant TIME = Instant.parse("2026-11-03T09:00:00Z");

    private FacePunchChallengeService service() {
        return new FacePunchChallengeService(repository,
                Clock.fixed(TIME, ZoneOffset.UTC), new SecureRandom());
    }

    @Test void issuanceStoresOnlyDigestAndShortExpiry() {
        FacePunchChallengeTicket ticket = service().issueForSelf(42L, 42L, FacePunchAction.PUNCH_IN);
        assertTrue(ticket.token().matches("[A-Za-z0-9_-]{43}"));
        assertEquals(FacePunchAction.PUNCH_IN, ticket.action());
        assertEquals(TIME.plusSeconds(90), ticket.expiresAt());
        ArgumentCaptor<FacePunchChallenge> saved = ArgumentCaptor.forClass(FacePunchChallenge.class);
        verify(repository).save(saved.capture());
        FacePunchChallenge row = saved.getValue();
        assertEquals(42L, row.getEmployeeId());
        assertEquals(FacePunchAction.PUNCH_IN, row.getAction());
        assertEquals(TIME, row.getIssuedAt());
        assertEquals(TIME.plusSeconds(90), row.getExpiresAt());
        assertNull(row.getConsumedAt());
        assertEquals(64, row.getTokenDigest().length());
        assertFalse(row.getTokenDigest().contains(ticket.token()));
    }

    @Test void crossEmployeeIssuanceAndConsumptionAreRejected() {
        FacePunchChallengeService sut = service();
        assertThrows(SecurityException.class,
                () -> sut.issueForSelf(43L, 42L, FacePunchAction.PUNCH_IN));
        assertThrows(SecurityException.class,
                () -> sut.consumeForSelf(43L, 42L, FacePunchAction.PUNCH_IN, "a".repeat(43)));
        verifyNoInteractions(repository);
    }

    @Test void usesAtomicOneRowResultAndRejectsReplay() {
        FacePunchChallengeService sut = service();
        FacePunchChallengeTicket issued = sut.issueForSelf(42L, 42L, FacePunchAction.PUNCH_OUT);
        when(repository.consumeOnce(eq(42L), eq(FacePunchAction.PUNCH_OUT), anyString(), eq(TIME)))
                .thenReturn(1, 0);
        assertTrue(sut.consumeForSelf(42L, 42L, FacePunchAction.PUNCH_OUT, issued.token()));
        assertFalse(sut.consumeForSelf(42L, 42L, FacePunchAction.PUNCH_OUT, issued.token()));
        verify(repository, times(2)).consumeOnce(eq(42L), eq(FacePunchAction.PUNCH_OUT),
                anyString(), eq(TIME));
    }

    @Test void actionBoundDigestAndInvalidTokenFailClosed() {
        FacePunchChallengeService sut = service();
        FacePunchChallengeTicket ticket = sut.issueForSelf(42L, 42L, FacePunchAction.PUNCH_IN);
        assertFalse(sut.consumeForSelf(42L, 42L, FacePunchAction.PUNCH_OUT, ticket.token()));
        assertFalse(sut.consumeForSelf(42L, 42L, FacePunchAction.PUNCH_IN, "bad token"));
        ArgumentCaptor<String> digest = ArgumentCaptor.forClass(String.class);
        verify(repository).consumeOnce(eq(42L), eq(FacePunchAction.PUNCH_OUT), digest.capture(), eq(TIME));
        // Same token has a different digest when the requested operation changes.
        ArgumentCaptor<FacePunchChallenge> saved = ArgumentCaptor.forClass(FacePunchChallenge.class);
        verify(repository).save(saved.capture());
        assertNotEquals(saved.getValue().getTokenDigest(), digest.getValue());
    }

    @Test void expirationIsCheckedUsingDatabaseTimePredicate() {
        FacePunchChallengeService sut = service();
        FacePunchChallengeTicket issued = sut.issueForSelf(42L, 42L, FacePunchAction.PUNCH_IN);
        Clock expiredClock = Clock.fixed(TIME.plus(Duration.ofSeconds(91)), ZoneOffset.UTC);
        FacePunchChallengeService expired = new FacePunchChallengeService(repository, expiredClock, new SecureRandom());
        // The mocked repository returns no updated row: it simulates the real DB predicate.
        assertFalse(expired.consumeForSelf(42L, 42L, FacePunchAction.PUNCH_IN, issued.token()));
        verify(repository).consumeOnce(eq(42L), eq(FacePunchAction.PUNCH_IN), anyString(),
                eq(TIME.plusSeconds(91)));
    }

    @Test void missingActionAndNullTokenNeverIssueApproval() {
        FacePunchChallengeService sut = service();
        assertThrows(NullPointerException.class, () -> sut.issueForSelf(42L, 42L, null));
        assertThrows(NullPointerException.class, () -> sut.consumeForSelf(42L, 42L, null, "a".repeat(43)));
        assertFalse(sut.consumeForSelf(42L, 42L, FacePunchAction.PUNCH_IN, null));
        verifyNoInteractions(repository);
    }
}