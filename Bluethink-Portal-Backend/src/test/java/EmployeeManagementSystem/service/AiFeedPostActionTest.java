package EmployeeManagementSystem.service;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AiFeedPostActionTest {
    @Test void aFeedPostNeedsOnlyItsTextOfSensibleLength() {
        assertEquals(Map.of("text", "Happy new year, team! #2027"),
                AiActionService.validate("FEED_POST", Map.of("text", "  Happy new year, team! #2027 ")));
        assertThrows(ResponseStatusException.class, () -> AiActionService.validate("FEED_POST", Map.of("text", "hi")));
        assertThrows(ResponseStatusException.class, () -> AiActionService.validate("FEED_POST", Map.of("text", "x".repeat(2001))));
        assertThrows(ResponseStatusException.class, () -> AiActionService.validate("FEED_POST", Map.of("text", "Hello all", "author", "someone")));
    }

    @Test void longAnswersAreShortenedForTheRatingsList() {
        assertEquals("short", AiFeedbackService.excerpt("short"));
        assertEquals(AiFeedbackService.EXCERPT, AiFeedbackService.excerpt("a".repeat(5000)).length());
    }
}
