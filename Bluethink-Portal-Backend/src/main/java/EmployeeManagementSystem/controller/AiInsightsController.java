package EmployeeManagementSystem.controller;

import EmployeeManagementSystem.service.AiInsightsService;
import EmployeeManagementSystem.service.AiModelUnavailableException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/** HR insights for HR, Admin (everyone) and managers (their direct reports). */
@RestController
@RequestMapping("/api/ai/insights")
public class AiInsightsController {
    private final AiInsightsService insights;
    private final EmployeeManagementSystem.service.AiAuditService audit;

    public AiInsightsController(AiInsightsService insights, EmployeeManagementSystem.service.AiAuditService audit) {
        this.insights = insights; this.audit = audit;
    }

    @GetMapping
    public ResponseEntity<AiInsightsService.Report> report(@RequestParam(defaultValue = "30") int days) {
        AiInsightsService.Report report = insights.report(days);
        audit.record("INSIGHTS", "SUCCESS");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(report);
    }

    @GetMapping("/today")
    public ResponseEntity<AiInsightsService.Today> today() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(insights.today());
    }

    @PostMapping("/summary")
    public ResponseEntity<Map<String, String>> summary() {
        try {
            String text = insights.summary();
            audit.record("INSIGHTS_SUMMARY", "SUCCESS");
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("text", text));
        } catch (AiModelUnavailableException off) {
            audit.record("INSIGHTS_SUMMARY", "UNAVAILABLE");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The AI summary is not available right now. The figures above are still correct.");
        }
    }
}
