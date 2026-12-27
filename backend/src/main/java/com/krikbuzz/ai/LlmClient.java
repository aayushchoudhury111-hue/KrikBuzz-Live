package com.krikbuzz.ai;

import java.time.Duration;
import java.util.Optional;

/** OpenAI-compatible text completion. Empty means no configured provider or all providers failed. */
public interface LlmClient {
 enum Purpose { FOREGROUND, ASK, MODERATION, SUMMARY, COMMENTARY }
 Optional<String> complete(String systemPrompt,String userPrompt,Duration timeout);
 default Optional<String> complete(Purpose purpose,String systemPrompt,String userPrompt,Duration timeout) {
  return complete(systemPrompt,userPrompt,timeout);
 }
 default boolean available(){return false;}
 default boolean available(Purpose purpose){return available();}
}
