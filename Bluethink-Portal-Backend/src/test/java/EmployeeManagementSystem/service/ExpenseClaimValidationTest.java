package EmployeeManagementSystem.service;

import EmployeeManagementSystem.entity.ExpenseClaim;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;

class ExpenseClaimValidationTest {
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    private static ExpenseClaim claim(String category, Double amount, LocalDate date) {
        ExpenseClaim e = new ExpenseClaim();
        e.setCategory(category);
        e.setAmount(amount);
        e.setExpenseDate(date);
        return e;
    }

    @Test void aNormalClaimIsAcceptedAndRounded() {
        ExpenseClaim e = claim("Travel", 250.456, TODAY);
        ExpenseServiceImpl.validate(e);
        assertEquals(250.46, e.getAmount(), 0.0001);
    }

    @Test void badAmountsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> ExpenseServiceImpl.validate(claim("Travel", -500.0, TODAY)));
        assertThrows(IllegalArgumentException.class, () -> ExpenseServiceImpl.validate(claim("Travel", 0.0, TODAY)));
        assertThrows(IllegalArgumentException.class, () -> ExpenseServiceImpl.validate(claim("Travel", null, TODAY)));
        assertThrows(IllegalArgumentException.class, () -> ExpenseServiceImpl.validate(claim("Travel", 2_000_000.0, TODAY)));
    }

    @Test void futureOrMissingDatesAndMissingCategoryAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> ExpenseServiceImpl.validate(claim("Travel", 100.0, TODAY.plusDays(1))));
        assertThrows(IllegalArgumentException.class, () -> ExpenseServiceImpl.validate(claim("Travel", 100.0, null)));
        assertThrows(IllegalArgumentException.class, () -> ExpenseServiceImpl.validate(claim(" ", 100.0, TODAY)));
    }
}