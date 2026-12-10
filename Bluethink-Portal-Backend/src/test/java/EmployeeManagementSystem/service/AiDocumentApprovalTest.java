package EmployeeManagementSystem.service;

import EmployeeManagementSystem.entity.AiKnowledgeChunk;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

class AiDocumentApprovalTest {

    @Test
    void approvedCompanyDocumentIsAccepted() {
        assertDoesNotThrow(() ->
            AiKnowledgeService.validateExternalApproval(
                "COMPANY",true));
    }

    @Test
    void companyDocumentWithoutApprovalIsRejected() {
        assertThrows(ResponseStatusException.class,() ->
            AiKnowledgeService.validateExternalApproval(
                "COMPANY",false));
    }

    @Test
    void managementDocumentIsRejected() {
        assertThrows(ResponseStatusException.class,() ->
            AiKnowledgeService.validateExternalApproval(
                "MANAGEMENT",true));
    }

    @Test
    void hrDocumentIsRejected() {
        assertThrows(ResponseStatusException.class,() ->
            AiKnowledgeService.validateExternalApproval(
                "HR_RESTRICTED",true));
    }

    @Test
    void adminDocumentIsRejected() {
        assertThrows(ResponseStatusException.class,() ->
            AiKnowledgeService.validateExternalApproval(
                "ADMIN_RESTRICTED",true));
    }

    @Test
    void missingClassificationIsRejected() {
        assertThrows(ResponseStatusException.class,() ->
            AiKnowledgeService.validateExternalApproval(
                null,true));
    }

    @Test
    void legacyDocumentDefaultsAreRestricted() {
        var row=new AiKnowledgeChunk();

        assertEquals("UNCLASSIFIED",row.classification);
        assertFalse(row.externalProcessingApproved);
    }
}