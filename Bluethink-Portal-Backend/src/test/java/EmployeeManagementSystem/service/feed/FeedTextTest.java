package EmployeeManagementSystem.service.feed;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class FeedTextTest {
    @Test void findsMentionsButNotEmailAddresses() {
        assertEquals(List.of("EMP0002", "ravi.k"), FeedText.mentions("Thanks @EMP0002 and @ravi.k. Mail hr@bluethink.in or @EMP0002 again"));
        assertEquals(List.of(), FeedText.mentions("no one here, just me@example.com"));
    }

    @Test void findsHashtagsInLowerCaseButNotLinkFragments() {
        assertEquals(List.of("teamlunch", "diwali2026"), FeedText.tags("#TeamLunch today! #diwali2026 #teamlunch https://x.in/page#section"));
        assertEquals(List.of("होली"), FeedText.tags("Happy #होली"));
        assertTrue(FeedText.hasTag("Fun at the #offsite", "offsite"));
        assertFalse(FeedText.hasTag("Fun at the #offsite2", "offsite"));
    }

    @Test void acceptsOnlyValidTagSearches() {
        assertEquals("teamlunch", FeedText.normaliseTag("#TeamLunch"));
        assertNull(FeedText.normaliseTag("#a"));
        assertNull(FeedText.normaliseTag("drop table;"));
    }
}
