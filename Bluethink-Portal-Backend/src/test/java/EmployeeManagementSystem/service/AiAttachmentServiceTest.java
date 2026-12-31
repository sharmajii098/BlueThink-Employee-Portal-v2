package EmployeeManagementSystem.service;

import EmployeeManagementSystem.aiservice.AiPrivacyGuard;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AiAttachmentServiceTest {
    private static void signIn(String who) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(who, "n/a", List.of()));
    }
    @AfterEach void signOut() { SecurityContextHolder.clearContext(); }

    @Test void filesAreRecognisedByNameAndFirstBytes() {
        assertEquals("application/pdf", AiAttachmentService.kindOf("Policy.PDF", "%PDF-1.7 ...".getBytes()));
        assertNull(AiAttachmentService.kindOf("virus.pdf", "MZ\u0090\u0000".getBytes()));
        assertEquals("text/csv", AiAttachmentService.kindOf("leave.csv", "name,days\nAsha,2".getBytes()));
        assertNull(AiAttachmentService.kindOf("setup.exe", "MZ".getBytes()));
        assertEquals("image/png", AiAttachmentService.kindOf("x.png", new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0}));
    }

    @Test void identityBankAndContactNumbersAreHiddenButTheRestStays() {
        String masked = AiPrivacyGuard.mask("Asha, PAN ABCDE1234F, phone 9876543210, Aadhaar 2345 6789 0123, salary 45000 on 2026-12-01");
        assertFalse(masked.contains("ABCDE1234F"));
        assertFalse(masked.contains("9876543210"));
        assertFalse(masked.contains("2345 6789 0123"));
        assertTrue(masked.contains("salary 45000 on 2026-12-01"));
        assertTrue(AiPrivacyGuard.inspect(masked).isEmpty());
    }

    @Test void spreadsheetsAndWordFilesBecomeText() throws Exception {
        ByteArrayOutputStream xlsx = new ByteArrayOutputStream();
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
            var sheet = book.createSheet("Leave");
            var head = sheet.createRow(0); head.createCell(0).setCellValue("Name"); head.createCell(1).setCellValue("Days");
            var row = sheet.createRow(1); row.createCell(0).setCellValue("Asha"); row.createCell(1).setCellValue(3);
            book.write(xlsx);
        }
        String sheetText = AiAttachmentService.extract("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsx.toByteArray());
        assertTrue(sheetText.contains("Sheet: Leave"), sheetText);
        assertTrue(sheetText.contains("Asha | 3"), sheetText);

        ByteArrayOutputStream docx = new ByteArrayOutputStream();
        try (var doc = new org.apache.poi.xwpf.usermodel.XWPFDocument()) {
            doc.createParagraph().createRun().setText("Work from home is allowed two days a week.");
            doc.write(docx);
        }
        assertTrue(AiAttachmentService.extract("application/vnd.openxmlformats-officedocument.wordprocessingml.document", docx.toByteArray())
                .contains("two days a week"));
    }

    @Test void onlyThePersonWhoAttachedAFileCanUseIt() throws Exception {
        AiAttachmentService service = new AiAttachmentService(false, "127.0.0.1", 1);
        signIn("EMP0001");
        var view = service.attach(new MockMultipartFile("file", "notes.txt", "text/plain",
                "Team outing on 10 Jan. Contact 9876543210.".getBytes(StandardCharsets.UTF_8)));
        assertEquals("text", view.kind());
        assertNotNull(view.note());
        var mine = service.resolve(List.of(view.id()));
        assertTrue(mine.get(0).text().contains("Team outing on 10 Jan"));
        assertFalse(mine.get(0).text().contains("9876543210"));
        signIn("EMP0002");
        assertThrows(IllegalArgumentException.class, () -> service.resolve(List.of(view.id())));
        service.remove(view.id());
        signIn("EMP0001");
        assertEquals(1, service.resolve(List.of(view.id())).size());
        service.remove(view.id());
        assertThrows(IllegalArgumentException.class, () -> service.resolve(List.of(view.id())));
    }

    @Test void unsupportedOrEmptyFilesAreRefused() {
        AiAttachmentService service = new AiAttachmentService(false, "127.0.0.1", 1);
        signIn("EMP0001");
        assertThrows(ResponseStatusException.class, () -> service.attach(new MockMultipartFile("file", "run.exe", "application/octet-stream", "MZ".getBytes())));
        assertThrows(ResponseStatusException.class, () -> service.attach(new MockMultipartFile("file", "empty.txt", "text/plain", new byte[0])));
        assertThrows(ResponseStatusException.class, () -> service.attach(new MockMultipartFile("file", "blank.txt", "text/plain", "   ".getBytes())));
    }

    @Test void whenTheVirusScannerIsRequiredButDownNothingIsAccepted() {
        AiAttachmentService service = new AiAttachmentService(true, "127.0.0.1", 1);
        signIn("EMP0001");
        var refused = assertThrows(ResponseStatusException.class,
                () -> service.attach(new MockMultipartFile("file", "a.txt", "text/plain", "hello team".getBytes())));
        assertEquals(503, refused.getStatusCode().value());
    }

    @Test void photosGoAsImagePartsAndFileTextIsMarkedAsData() {
        var photo = new AiAttachmentService.Attachment("i", "o", "slip.png", "image", "image/png", "", new byte[]{1, 2}, null, java.time.Instant.now());
        var file = new AiAttachmentService.Attachment("j", "o", "plan.csv", "text", "text/csv", "a,b", null, null, java.time.Instant.now());
        var turn = AiAgentService.userTurnWithFiles("what is this?", List.of(file, photo));
        assertEquals("user", turn.get("role"));
        var parts = (List<?>) turn.get("content");
        assertEquals(2, parts.size());
        assertTrue(parts.get(0).toString().contains("===FILE plan.csv"));
        assertTrue(parts.get(1).toString().contains("data:image/png;base64,AQI="));
        assertEquals("what is this?\n\n===FILE plan.csv\na,b\n===END FILE", AiAgentService.userTurnWithFiles("what is this?", List.of(file)).get("content"));
    }
}
