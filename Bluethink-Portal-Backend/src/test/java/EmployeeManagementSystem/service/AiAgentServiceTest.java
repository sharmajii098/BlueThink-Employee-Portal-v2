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

        @Override public JsonNode streamChatCompletion(List<Map<String, Object>> messages, List<Map<String, Object>> tools,
                                                       java.util.function.Consumer<String> onText) {
            JsonNode reply = chatCompletion(messages, tools);
            String text = reply.path("choices").path(0).path("message").path("content").asText("");
            for (int i = 0; i < text.length(); i += 4) onText.accept(text.substring(i, Math.min(text.length(), i + 4)));
            return reply;
        }
    }

    /** Records what the chat screen would be shown. */
    static final class Screen implements AiAgentService.Events {
        final StringBuilder text = new StringBuilder();
        final List<String> events = new ArrayList<>();
        final List<AiActionService.Preview> cards = new ArrayList<>();
        final List<Map<String, String>> downloads = new ArrayList<>();
        @Override public boolean rich() { return true; }
        @Override public void status(String t) { events.add("status:" + t); }
        @Override public void token(String t) { text.append(t); }
        @Override public void reset() { text.setLength(0); events.add("reset"); }
        @Override public void source(String title, String detail) { events.add("source:" + title + "|" + detail); }
        @Override public void action(AiActionService.Preview p) { cards.add(p); }
        @Override public void download(Map<String, String> report) { downloads.add(report); }
    }

    private static String call(String name, String argumentsJson) throws Exception {
        return "{\"choices\":[{\"message\":{\"content\":\"\",\"tool_calls\":[{\"id\":\"c1\",\"type\":\"function\",\"function\":"
                + "{\"name\":\"" + name + "\",\"arguments\":" + JSON.writeValueAsString(argumentsJson) + "}}]}}]}";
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

    @Test void aStreamedAnswerArrivesInPiecesAndLeadInTextIsCleared() {
        String leadIn = "{\"choices\":[{\"message\":{\"content\":\"Let me check.\",\"tool_calls\":[{\"id\":\"c1\",\"type\":\"function\",\"function\":"
                + "{\"name\":\"portal_records\",\"arguments\":\"{\\\"query\\\":\\\"my leave balance\\\"}\"}}]}}]}";
        ScriptedProvider provider = new ScriptedProvider(leadIn, text("You have **4** casual leaves left."));
        AiAgentService agent = new AiAgentService(provider, Map.of("portal_records", q -> "Casual leave: 4 days"), n -> List.of());
        Screen screen = new Screen();
        String answer = agent.answer("how many leaves left?", screen);
        assertEquals("You have **4** casual leaves left.", answer);
        assertEquals(answer, screen.text.toString());
        assertTrue(screen.events.contains("reset"));
        assertTrue(screen.events.contains("status:Checking your portal records…"));
        assertTrue(screen.events.contains("source:Portal records|my leave balance"));
    }

    @Test void documentSourcesAreListedWithTheirPassages() {
        Screen screen = new Screen();
        AiAgentService.reportSources("company_documents", "leave policy",
                "Answer text\n\nRetrieved sources:\n[S1] Leave Policy 2026 — source abc-1, passage 3, page 2\n[S2] Handbook — source x, passage 1", screen);
        assertEquals(List.of("source:Leave Policy 2026|passage 3, page 2", "source:Handbook|passage 1"), screen.events);
    }

    @Test void anActionBecomesAConfirmCardAndIsNeverSubmittedByTheAi() throws Exception {
        ScriptedProvider provider = new ScriptedProvider(
                call("prepare_action", "{\"type\":\"LEAVE_REQUEST\",\"fields\":{\"startDate\":\"2027-01-04\",\"endDate\":\"2027-01-04\",\"leaveType\":\"Casual Leave\",\"leaveDurationType\":\"FULL_DAY\",\"reason\":\"Family function\"}}"),
                text("I've prepared your leave request. Please check the card and press Confirm."));
        AiAgentService agent = new AiAgentService(provider, Map.of(), n -> List.of());
        List<AiActionService.Draft> drafts = new ArrayList<>();
        agent.preparer(d -> { drafts.add(d); return new AiActionService.Preview("tok", d.type(), d.fields(), "Submit FULL_DAY leave", java.time.Instant.now().plusSeconds(600)); });
        Screen screen = new Screen();
        agent.answer("apply casual leave on 4 Jan for a family function", screen);
        assertEquals(1, drafts.size());
        assertEquals("LEAVE_REQUEST", drafts.get(0).type());
        assertEquals("Casual Leave", drafts.get(0).fields().get("leaveType"));
        assertEquals(1, screen.cards.size());
        Object toolResult = provider.requests.get(1).get(provider.requests.get(1).size() - 1).get("content");
        assertTrue(toolResult.toString().contains("Nothing is submitted until the user presses Confirm"));
    }

    @Test void actionsAreOnlyOfferedWhereAConfirmCardCanBeShown() {
        ScriptedProvider provider = new ScriptedProvider(text("ok"));
        AiAgentService agent = new AiAgentService(provider, Map.of(), n -> List.of());
        agent.preparer(d -> { throw new AssertionError("must not prepare"); });
        agent.answer("hello");
        assertEquals(2, provider.toolCounts.get(0));
        assertTrue(agent.prepareAction("{\"type\":\"FEED_POST\",\"fields\":{\"text\":\"hi all\"}}", AiAgentService.Events.NONE).contains("not available"));
        assertTrue(agent.prepareAction("{\"type\":\"REVIEW_LEAVE\",\"fields\":{}}", new Screen()).startsWith("Unsupported action type"));
        assertTrue(agent.prepareAction("{\"type\":\"FEED_POST\",\"fields\":{\"text\":\"PAN ABCDE1234F\"}}", new Screen()).contains("identity numbers"));
    }

    @Test void aRejectedDraftAsksTheUserForTheMissingDetail() {
        AiAgentService agent = new AiAgentService(new ScriptedProvider(), Map.of(), n -> List.of());
        agent.preparer(d -> { throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Reason must contain 3 to 900 characters."); });
        String result = agent.prepareAction("{\"type\":\"LEAVE_REQUEST\",\"fields\":{\"reason\":\"x\"}}", new Screen());
        assertTrue(result.contains("Reason must contain 3 to 900 characters."));
        assertTrue(result.contains("Ask the user"));
    }

    @Test void reportsBecomeDownloadButtonsForTheExistingReportPages() {
        AiAgentService agent = new AiAgentService(new ScriptedProvider(), Map.of(), n -> List.of());
        Screen screen = new Screen();
        agent.makeReport("{\"report\":\"attendance\",\"format\":\"pdf\",\"from\":\"2026-12-01\",\"to\":\"2026-12-31\"}", screen);
        assertEquals("/ai/reports/attendance.pdf", screen.downloads.get(0).get("path"));
        assertEquals("self", screen.downloads.get(0).get("scope"));
        assertTrue(agent.makeReport("{\"report\":\"detailed\",\"format\":\"xlsx\",\"from\":\"2026-10-01\",\"to\":\"2026-12-31\"}", screen).contains("1 to 31 days"));
        assertTrue(agent.makeReport("{\"report\":\"salary\",\"format\":\"xlsx\"}", screen).startsWith("Use report"));
        agent.makeReport("{\"report\":\"overview\",\"format\":\"xlsx\"}", screen);
        assertEquals("/ai/reports/overview.xlsx", screen.downloads.get(1).get("path"));
    }

    @Test void streamedChunksAreJoinedIntoOneReply() throws Exception {
        List<String> shown = new ArrayList<>();
        AiProviderClient.StreamAssembler assembler = new AiProviderClient.StreamAssembler(JSON, shown::add);
        assembler.accept("{\"choices\":[{\"delta\":{\"role\":\"assistant\",\"content\":\"Hel\"}}]}");
        assembler.accept("{\"choices\":[{\"delta\":{\"content\":\"lo\"}}]}");
        assembler.accept("{\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"t1\",\"function\":{\"name\":\"portal_records\",\"arguments\":\"{\\\"query\\\":\"}}]}}]}");
        assembler.accept("{\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"\\\"my leave\\\"}\"}}]}}]}");
        JsonNode message = assembler.result().path("choices").path(0).path("message");
        assertEquals(List.of("Hel", "lo"), shown);
        assertEquals("Hello", message.path("content").asText());
        assertEquals("t1", message.path("tool_calls").path(0).path("id").asText());
        assertEquals("{\"query\":\"my leave\"}", message.path("tool_calls").path(0).path("function").path("arguments").asText());
        assertThrows(java.io.IOException.class, () -> assembler.accept("{\"error\":{\"message\":\"bad\"}}"));
    }

    @Test void theChatOnScreenIsSentSoDetailsAreNotAskedAgain() {
        ScriptedProvider provider = new ScriptedProvider(text("Done."));
        AiAgentService agent = new AiAgentService(provider, Map.of(), n -> List.<String[]>of(new String[]{"old saved question", "old"}));
        agent.answer("family function", new Screen(), List.of(), List.of(
                new AiAgentService.Turn("assistant", "Hello!"),
                new AiAgentService.Turn("user", "apply leave for tomorrow"),
                new AiAgentService.Turn("assistant", "Which leave type and reason?"),
                new AiAgentService.Turn("user", "casual leave, call me on 9876543210")));
        List<Map<String, Object>> sent = provider.requests.get(0);
        assertEquals(List.of("system", "user", "assistant", "user", "user"), sent.stream().map(m -> m.get("role")).toList());
        assertEquals("apply leave for tomorrow", sent.get(1).get("content"));
        assertFalse(sent.get(3).get("content").toString().contains("9876543210"));
        assertFalse(sent.get(0).get("content").toString().contains("old saved question"));
        assertEquals("family function", sent.get(4).get("content"));
    }
}
