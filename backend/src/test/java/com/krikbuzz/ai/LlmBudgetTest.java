package com.krikbuzz.ai;

import java.time.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LlmBudgetTest {
    @Test void reservesDailyCapacityForForeground() {
        var budget = new LlmBudget(null, false);
        assertTrue(budget.trySpend("Groq", true, 3, 1));
        assertTrue(budget.trySpend("Groq", true, 3, 1));
        assertFalse(budget.trySpend("Groq", true, 3, 1));
        assertTrue(budget.trySpend("Groq", false, 3, 1));
        assertFalse(budget.trySpend("Groq", false, 3, 1));
        assertTrue(budget.trySpend("Gemini", false, 3, 1));
    }
    @Test void foregroundAndIntervalBlockCommentary() {
        var budget = new LlmBudget(null, false);
        try (var scope = budget.beginForeground()) {
            assertEquals(-1, budget.reserveCommentary(12));
        }
        assertEquals(0, budget.reserveCommentary(12));
        assertEquals(-1, budget.reserveCommentary(13));
    }
    @Test void respectsRetryAfterSecondsAndDateWithTenMinuteFallback() {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        assertEquals(Duration.ofSeconds(45), ProviderChain.retryAfter("45", now));
        assertEquals(Duration.ofMinutes(2), ProviderChain.retryAfter("Thu, 1 Jan 2026 00:02:00 GMT", now));
        assertEquals(Duration.ofMinutes(10), ProviderChain.retryAfter(null, now));
        assertEquals(Duration.ofMinutes(10), ProviderChain.retryAfter("invalid", now));
    }
}
