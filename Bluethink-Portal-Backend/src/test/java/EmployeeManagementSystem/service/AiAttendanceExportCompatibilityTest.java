package EmployeeManagementSystem.service;

import EmployeeManagementSystem.controller.AiAttendanceReportController;

import org.junit.jupiter.api.Test;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiAttendanceExportCompatibilityTest {

    private final LocalDate from =
            LocalDate.of(2026,11,1);

    private final LocalDate to =
            LocalDate.of(2026,11,7);

    private final String attendance =
            "Your attendance\n"
            + "Synthetic employee | 2026-11-02 | PRESENT\n"
            + "Source: HRMS attendance table.";

    @Test
    void xlsxContainsAttendanceOnly() throws Exception {

        var ai=mock(AiAssistantService.class);

        when(ai.authorizedAttendanceReport(from,to,"self"))
                .thenReturn(attendance);

        var service=new AiReportExportService(
                ai,mock(AiV10AnalyticsService.class));

        byte[] bytes=service.attendanceXlsx(from,to,"self");

        try(var book=new XSSFWorkbook(
                new ByteArrayInputStream(bytes))) {

            assertEquals(1,book.getNumberOfSheets());

            StringBuilder text=new StringBuilder();

            for(var row:book.getSheetAt(0)) {
                for(var cell:row) {
                    text.append(cell.toString()).append("\n");
                }
            }

            assertTrue(text.toString().contains("PRESENT"));
            assertTrue(text.toString().contains("Synthetic employee"));
            assertFalse(text.toString().contains("Payroll"));
            assertFalse(text.toString().contains("Timesheet"));
        }

        verify(ai).authorizedAttendanceReport(from,to,"self");
        verifyNoMoreInteractions(ai);
    }

    @Test
    void pdfContainsAttendanceOnly() throws Exception {

        var ai=mock(AiAssistantService.class);

        when(ai.authorizedAttendanceReport(from,to,"self"))
                .thenReturn(attendance);

        var service=new AiReportExportService(
                ai,mock(AiV10AnalyticsService.class));

        byte[] bytes=service.attendancePdf(from,to,"self");

        try(var doc=Loader.loadPDF(bytes)) {

            String text=new PDFTextStripper().getText(doc);

            assertTrue(text.contains("PRESENT"));
            assertTrue(text.contains("Synthetic employee"));
            assertFalse(text.contains("Payroll"));
            assertFalse(text.contains("Timesheet"));
        }

        verify(ai).authorizedAttendanceReport(from,to,"self");
        verifyNoMoreInteractions(ai);
    }

    @Test
    void pdfEndpointReturnsCorrectHeaders() throws Exception {

        var reports=mock(AiReportExportService.class);
        var audit=mock(AiAuditService.class);

        when(reports.attendancePdf(from,to,"self"))
                .thenReturn(new byte[]{1,2,3});

        var controller=new AiAttendanceReportController(
                reports,audit);

        var result=controller.attendance(
                "pdf",from,to,"self");

        assertEquals(HttpStatus.OK,result.getStatusCode());

        assertEquals(
                "application/pdf",
                result.getHeaders().getContentType().toString());

        assertTrue(
                result.getHeaders().getCacheControl()
                    .contains("no-store"));

        verify(audit).record(
                "ATTENDANCE_EXPORT_PDF","SUCCESS");
    }

    @Test
    void xlsxEndpointReturnsCorrectType() throws Exception {

        var reports=mock(AiReportExportService.class);
        var audit=mock(AiAuditService.class);

        when(reports.attendanceXlsx(from,to,"self"))
                .thenReturn(new byte[]{1,2,3});

        var controller=new AiAttendanceReportController(
                reports,audit);

        var result=controller.attendance(
                "xlsx",from,to,"self");

        assertEquals(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                result.getHeaders().getContentType().toString());

        verify(audit).record(
                "ATTENDANCE_EXPORT_XLSX","SUCCESS");
    }

    @Test
    void unsupportedFormatIsRejectedBeforeExport() {

        var reports=mock(AiReportExportService.class);

        var controller=new AiAttendanceReportController(
                reports,mock(AiAuditService.class));

        var ex=assertThrows(
                ResponseStatusException.class,
                ()->controller.attendance(
                    "csv",from,to,"self"));

        assertEquals(400,ex.getStatusCode().value());

        verifyNoInteractions(reports);
    }

    @Test
    void deniedExportDoesNotReturnDocument() throws Exception {

        var reports=mock(AiReportExportService.class);
        var audit=mock(AiAuditService.class);

        when(reports.attendancePdf(from,to,"team"))
                .thenThrow(new AccessDeniedException("Denied"));

        var controller=new AiAttendanceReportController(
                reports,audit);

        assertThrows(
                AccessDeniedException.class,
                ()->controller.attendance(
                    "pdf",from,to,"team"));

        verify(audit).record(
                "ATTENDANCE_EXPORT_PDF","DENIED");
    }

    @Test
    void invalidDateRequestReturnsBadRequest() throws Exception {

        var reports=mock(AiReportExportService.class);
        var audit=mock(AiAuditService.class);

        when(reports.attendancePdf(to,from,"self"))
                .thenThrow(new IllegalArgumentException(
                    "Invalid date"));

        var controller=new AiAttendanceReportController(
                reports,audit);

        var ex=assertThrows(
                ResponseStatusException.class,
                ()->controller.attendance(
                    "pdf",to,from,"self"));

        assertEquals(400,ex.getStatusCode().value());

        verify(audit).record(
                "ATTENDANCE_EXPORT_PDF","INVALID_REQUEST");
    }
}