package EmployeeManagementSystem.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AiAgentServiceTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    /** Plays back scripted model replies and records every request it receives. */
    static final class ScriptedProvider extends AiProviderClient {
        final Deque<String> replies = new ArrayDeque<>();
        final List<List<Map<String, Object>>> requests = new ArrayList<>();
        final List<Integer> toolCounts = new ArrayList<>();

        ScriptedProvider(String... replies) {
            super(new MockEnvironment());
            this.replies.addAll(List.of(replies));
        }

        @Override public boolean agentEnabled() { return true; }

        @Override public JsonNode chatCompletion(List<Map<String, Object>> messages, List<Map<String, Object>> tools) {
            requests.add(List.copyOf(messages));
            toolCounts.add(tools.size());
            try { return JSON.readTree(replies.removeFirst()); }
            catch (Exception e) { throw new IllegalStateException(e); }
        }
    }

    private static String toolCall(String name, String query) {
        return "{\"choices\":[{\"message\":{\"content\":\"\",\"tool_calls\":[{\"id\":\"c1\",\"type\":\"function\",\"function\":"
                + "{\"name\":\"" + name + "\",\"arguments\":\"{\\\"query\\\":\\\"" + query + "\\\"}\"}}]}}]}";
    }

    private static String text(String answer) {
        return "{\"choices\":[{\"message\":{\"content\":\"" + answer + "\"}}]}";
    }

    @Test void usesThePortalToolAndAnswersFromItsResult() {
        ScriptedProvider provider = new ScriptedProvider(toolCall("portal_records", "my leave balance"), text("Aapke 4 casual leave bache hain."));
        List<String> asked = new ArrayList<>();
        AiAgentService agent = new AiAgentService(provider,
                Map.of("portal_records", q -> { asked.add(q); return "Casual leave: 4 days remaining"; }), n -> List.of());

        assertEquals("Aapke 4 casual leave bache hain.", agent.answer("kitni chutti bachi hai?"));
        assertEquals(List.of("my leave balance"), asked);
        List<Map<String, Object>> second = provider.requests.get(1);
        Map<String, Object> toolResult = second.get(second.size() - 1);
        assertEquals("tool", toolResult.get("role"));
        assertEquals("c1", toolResult.get("tool_call_id"));
        assertEquals("Casual leave: 4 days remaining" + AiAgentService.RESULT_NOTE, toolResult.get("content"));
    }

    @Test void onlyEarlierQuestionsAreRememberedOldestFirst() {
        ScriptedProvider provider = new ScriptedProvider(text("Done."));
        new AiAgentService(provider, Map.of(), n -> List.of(new String[]{"second question", "All other days PRESENT"},
                new String[]{"first question", "View Attendance"})).answer("and last month?");
        List<Map<String, Object>> sent = provider.requests.get(0);
        assertEquals(List.of("system", "user"), sent.stream().map(m -> m.get("role")).toList());
        String system = (String) sent.get(0).get("content");
        assertTrue(system.indexOf("first question") < system.indexOf("second question"));
        assertFalse(system.contains("View Attendance"));
        assertFalse(system.contains("All other days PRESENT"));
        assertEquals("and last month?", sent.get(1).get("content"));
    }

    @Test void relativeDatesAreGivenExactlyIncludingTheYear() {
        String dates = AiAgentService.dateContext(java.time.LocalDate.of(2026, 12, 22));
        assertTrue(dates.contains("today is Tuesday 2026-12-22"));
        assertTrue(dates.contains("this week 2026-12-21 to 2026-12-22"));
        assertTrue(dates.contains("last month 2026-11-01 to 2026-11-30")); assertTrue(dates.contains("month before last 2026-10-01 to 2026-10-31"));
        assertTrue(dates.contains("tomorrow 2026-12-23"));
        assertTrue(AiAgentService.dateContext(java.time.LocalDate.of(2027, 1, 5)).contains("last month 2026-12-01 to 2026-12-31"));
    }

    @Test void contactDetailsAreMaskedAndIdentityNumbersAreWithheld() {
        String masked = AiAgentService.sanitize("Manager: asha@example.com, 9876543210");
        assertFalse(masked.contains("asha@example.com"));
        assertFalse(masked.contains("9876543210"));
        assertEquals(AiAgentService.BLOCKED, AiAgentService.sanitize("PAN ABCDE1234F"));
        assertEquals("No matching records.", AiAgentService.sanitize(" "));
    }

    @Test void badToolCallsGetAHelpfulResultNotAnError() {
        AiAgentService agent = new AiAgentService(new ScriptedProvider(), Map.of("portal_records", q -> "ok"), n -> List.of());
        assertEquals("Unknown tool.", agent.runTool("delete_everything", "{\"query\":\"x\"}"));
        assertTrue(agent.runTool("portal_records", "not json").contains("not valid JSON"));
        assertTrue(agent.runTool("portal_records", "{}").contains("short query"));
        assertEquals("ok" + AiAgentService.RESULT_NOTE, agent.runTool("portal_records", "{\"query\":\"my attendance\"}"));
    }

    @Test void aFailingToolDoesNotEndTheConversation() {
        AiAgentService agent = new AiAgentService(new ScriptedProvider(),
                Map.of("portal_records", q -> { throw new IllegalStateException("database down"); }), n -> List.of());
        assertEquals("This lookup is unavailable right now.", agent.runTool("portal_records", "{\"query\":\"my leave\"}"));
    }

    @Test void lookupsStopAfterTheLimitAndTheLastRoundOffersNoTools() {
        String[] replies = new String[AiAgentService.MAX_TOOL_ROUNDS + 1];
        java.util.Arrays.fill(replies, toolCall("portal_records", "x"));
        ScriptedProvider provider = new ScriptedProvider(replies);
        AiAgentService agent = new AiAgentService(provider, Map.of("portal_records", q -> "r"), n -> List.of());
        assertThrows(AiModelUnavailableException.class, () -> agent.answer("loop"));
        assertEquals(0, provider.toolCounts.get(provider.toolCounts.size() - 1));
    }

    @Test void identityNumbersInTheQuestionAreRejectedBeforeAnyCall() {
        ScriptedProvider provider = new ScriptedProvider(text("never"));
        AiAgentService agent = new AiAgentService(provider, Map.of(), n -> List.of());
        assertThrows(RuntimeException.class, () -> agent.answer("my PAN is ABCDE1234F"));
        assertTrue(provider.requests.isEmpty());
    }

    @Test void theAgentNeedsApprovalAnOpenQuestionListAndItsOwnSwitch() {
        MockEnvironment env = new MockEnvironment().withProperty("bluethink.ai.agent-enabled", "true")
                .withProperty("bluethink.ai.external-data-approved", "true");
        assertTrue(new AiProviderClient(env).agentEnabled());
        assertFalse(new AiProviderClient(new MockEnvironment().withProperty("bluethink.ai.agent-enabled", "true")
                .withProperty("bluethink.ai.external-data-approved", "true")
                .withProperty("bluethink.ai.restricted-questions", "true")).agentEnabled());
        assertFalse(new AiProviderClient(new MockEnvironment().withProperty("bluethink.ai.agent-enabled", "true")).agentEnabled());
        assertFalse(new AiProviderClient(new MockEnvironment()).agentEnabled());
    }
}
