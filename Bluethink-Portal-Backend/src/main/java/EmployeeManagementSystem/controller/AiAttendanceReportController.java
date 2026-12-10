package EmployeeManagementSystem.controller;

import EmployeeManagementSystem.service.AiReportExportService;
import EmployeeManagementSystem.service.AiAuditService;

import java.io.IOException;
import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/ai/reports")
public class AiAttendanceReportController {

    private final AiReportExportService reports;
    private final AiAuditService audit;

    public AiAttendanceReportController(
            AiReportExportService reports,
            AiAuditService audit) {

        this.reports=reports;
        this.audit=audit;
    }

    @GetMapping("/attendance.{format}")
    public ResponseEntity<byte[]> attendance(
            @PathVariable String format,
            @RequestParam
            @DateTimeFormat(iso=DateTimeFormat.ISO.DATE)
            LocalDate from,
            @RequestParam
            @DateTimeFormat(iso=DateTimeFormat.ISO.DATE)
            LocalDate to,
            @RequestParam(defaultValue="self")
            String scope) throws IOException {

        if (!"pdf".equals(format)
                && !"xlsx".equals(format)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unsupported attendance report format");
        }

        String event="ATTENDANCE_EXPORT_"
                + format.toUpperCase(java.util.Locale.ROOT);

        try {

            byte[] data="pdf".equals(format)
                    ? reports.attendancePdf(from,to,scope)
                    : reports.attendanceXlsx(from,to,scope);

            audit.record(event,"SUCCESS");

            MediaType type="pdf".equals(format)
                    ? MediaType.APPLICATION_PDF
                    : MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=BlueThink-attendance-"
                            +from+"-"+to+"."+format)
                    .contentType(type)
                    .body(data);

        } catch (AccessDeniedException ex) {

            audit.record(event,"DENIED");
            throw ex;

        } catch (IllegalArgumentException ex) {

            audit.record(event,"INVALID_REQUEST");

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid attendance report request");

        } catch (RuntimeException | IOException ex) {

            audit.record(event,"ERROR");
            throw ex;
        }
    }
}