package com.krikbuzz.ai;

import java.time.Duration;
import java.util.Optional;

/** OpenAI-compatible text completion. Empty means no configured provider or all providers failed. */
public interface LlmClient {
 Optional<String> complete(String systemPrompt,String userPrompt,Duration timeout);
 default boolean available(){return false;}
}
