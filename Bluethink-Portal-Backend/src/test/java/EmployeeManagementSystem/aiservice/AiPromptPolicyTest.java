package EmployeeManagementSystem.aiservice;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AiPromptPolicyTest {

    @Test
    void securityInstructionsPrecedeTask() {
        String result = AiPromptPolicy.protect(
            "Summarize the approved leave policy."
        );

        assertTrue(result.contains("SECURITY RULES:"));
        assertTrue(result.contains("PORTAL TASK INSTRUCTIONS:"));

        assertTrue(
            result.indexOf("SECURITY RULES:")
            < result.indexOf("PORTAL TASK INSTRUCTIONS:")
        );
    }

    @Test
    void originalTaskIsPreserved() {
        String task = "Explain the attendance policy.";

        assertTrue(
            AiPromptPolicy.protect(task).contains(task)
        );
    }

    @Test
    void emptyInstructionsAreRejected() {
        assertThrows(
            IllegalArgumentException.class,
            () -> AiPromptPolicy.protect("")
        );
    }

    @Test
    void nullInstructionsAreRejected() {
        assertThrows(
            IllegalArgumentException.class,
            () -> AiPromptPolicy.protect(null)
        );
    }

    @Test
    void blankInstructionsAreRejected() {
        assertThrows(
            IllegalArgumentException.class,
            () -> AiPromptPolicy.protect("   ")
        );
    }
}