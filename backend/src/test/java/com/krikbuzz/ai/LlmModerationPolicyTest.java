package com.krikbuzz.ai;

import com.krikbuzz.match.WordListModerationPolicy;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LlmModerationPolicyTest {
    private final LlmClient llm=mock(LlmClient.class);
    private final LlmModerationPolicy policy=new LlmModerationPolicy(new WordListModerationPolicy(),llm);

    @Test void localBlocksWithoutCallingProvider() {
        assertTrue(policy.blocked("I will kill you"));
        verifyNoInteractions(llm);
    }

    @Test void providerGetsTimeAndCanBlock() {
        when(llm.available(LlmClient.Purpose.MODERATION)).thenReturn(true);
        when(llm.complete(eq(LlmClient.Purpose.MODERATION),anyString(),eq("targeted abuse"),eq(Duration.ofSeconds(6))))
                .thenReturn(Optional.of("BLOCK"));
        assertTrue(policy.blocked("targeted abuse"));
    }

    @Test void missingInvalidAndFailedProviderUseLocalList() {
        assertFalse(policy.blocked("he killed that bowling attack"));
        when(llm.available(LlmClient.Purpose.MODERATION)).thenReturn(true);
        when(llm.complete(eq(LlmClient.Purpose.MODERATION),anyString(),anyString(),any()))
                .thenReturn(Optional.empty(),Optional.of("unexpected")).thenThrow(new IllegalStateException());
        assertFalse(policy.blocked("great over"));
        assertFalse(policy.blocked("great over"));
        assertFalse(policy.blocked("great over"));
    }
}
