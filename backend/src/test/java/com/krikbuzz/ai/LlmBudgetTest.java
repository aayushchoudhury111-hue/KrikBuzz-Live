package com.krikbuzz.ai;

import java.time.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LlmBudgetTest {
    @Test void reservesDailyCapacityForForeground() {
        var budget = new LlmBudget(null, false);
        assertEquals(LlmBudget.Spend.ALLOWED,budget.spend("Groq", true, 3, 1));
        assertEquals(LlmBudget.Spend.ALLOWED,budget.spend("Groq", true, 3, 1));
        assertEquals(LlmBudget.Spend.DAILY_LIMIT,budget.spend("Groq", true, 3, 1));
        assertEquals(LlmBudget.Spend.ALLOWED,budget.spend("Groq", false, 3, 1));
        assertEquals(LlmBudget.Spend.DAILY_LIMIT,budget.spend("Groq", false, 3, 1));
        assertEquals(LlmBudget.Spend.ALLOWED,budget.spend("Gemini", false, 3, 1));
    }
    @Test void foregroundAndIntervalBlockCommentary() {
        var budget = new LlmBudget(null, false);
        try (var scope = budget.beginForeground()) {
            assertEquals(-1, budget.reserveCommentary(12));
        }
        assertEquals(0, budget.reserveCommentary(12));
        assertEquals(-1, budget.reserveCommentary(13));
    }
    @Test void commentaryIntervalIsClampedAndFailedBatchesCanRetry() {
        var budget=new LlmBudget(null,false,1000);
        assertEquals(1_440_000,budget.commentaryIntervalMs());
        assertEquals(1_440_000,new LlmBudget(null,false).commentaryIntervalMs());
        assertEquals(0,budget.reserveCommentary(12));
        assertEquals(-1,budget.reserveCommentary(12));
    }
    @Test void commentaryCapPreservesForegroundAndPacesRequests() {
        var budget=new LlmBudget(null,false,30_000,2,10,3);
        assertEquals(43_200_000,budget.commentaryIntervalMs());
        assertEquals(LlmBudget.Spend.ALLOWED,budget.spend("Gemini",true,10,3));
        assertEquals(LlmBudget.Spend.ALLOWED,budget.spend("Gemini",true,10,3));
        assertEquals(LlmBudget.Spend.COMMENTARY_LIMIT,budget.spend("Gemini",true,10,3));
        assertEquals(LlmBudget.Spend.ALLOWED,budget.spend("Gemini",false,10,3));
        assertEquals(-1,new LlmBudget(null,false,30_000,0,10,3).reserveCommentary(1));
    }
    @Test void respectsRetryAfterSecondsAndDateWithTenMinuteFallback() {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        assertEquals(Duration.ofSeconds(45), ProviderChain.retryAfter("45", now));
        assertEquals(Duration.ofMinutes(2), ProviderChain.retryAfter("Thu, 1 Jan 2026 00:02:00 GMT", now));
        assertEquals(Duration.ofMinutes(10), ProviderChain.retryAfter(null, now));
        assertEquals(Duration.ofMinutes(10), ProviderChain.retryAfter("invalid", now));
    }
}
