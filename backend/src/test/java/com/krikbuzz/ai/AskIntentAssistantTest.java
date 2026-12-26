package com.krikbuzz.ai;

import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AskIntentAssistantTest {
    @Test void hindiFallbackAcceptsOnlySupportedIntentsAndRefusesPredictions() {
        LlmClient llm=mock(LlmClient.class);
        when(llm.available()).thenReturn(true);
        when(llm.complete(anyString(),anyString(),any(Duration.class)))
                .thenReturn(Optional.of("{\"intent\":\"SCORE\",\"answer\":\"invented\"}"));
        AskIntentAssistant assistant=new AskIntentAssistant(llm,new ObjectMapper());
        assertEquals("SCORE",assistant.resolveHindi("मैच की स्थिति बताइए").intent());
        assertNull(assistant.resolveHindi("जरा बताइए"));
        assertNull(assistant.resolveHindi("kaun jeetega"));
    }
    @Test void worksWithoutKeysAndRefusesPredictions() {
        LlmClient llm=mock(LlmClient.class);
        AskIntentAssistant assistant=new AskIntentAssistant(llm,new ObjectMapper());
        assertEquals("WICKETKEEPER",assistant.resolve("Who is keeping wickets?").intent());
        assertEquals("VENUE",assistant.resolve("What is the name of the stadium?").intent());
        assertNull(assistant.resolve("Who will win?"));
        verify(llm,never()).complete(anyString(),anyString(),any());
    }

    @Test void modelCannotSupplyFactsOrAnUnrecognizedIntent() {
        LlmClient llm=mock(LlmClient.class);
        when(llm.available()).thenReturn(true);
        when(llm.complete(anyString(),anyString(),any(Duration.class)))
                .thenReturn(Optional.of("{\"intent\":\"SCORE\",\"answer\":\"invented\"}"));
        AskIntentAssistant assistant=new AskIntentAssistant(llm,new ObjectMapper());
        assertEquals("STADIUM_TYPE",assistant.resolve("What kind of stadium is it?").intent());
    }
}
