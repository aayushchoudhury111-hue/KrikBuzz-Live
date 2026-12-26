package com.krikbuzz.ai;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class ProviderChain implements LlmClient {
    private static final Logger LOG = LoggerFactory.getLogger(ProviderChain.class);

    private record Provider(String base, String key, String model, String name) {
        boolean configured() { return key != null && !key.isBlank(); }
    }

    private final List<Provider> providers;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final Map<String, Long> cooldownUntil = new ConcurrentHashMap<>();

    public ProviderChain(ObjectMapper json,
            @Value("${app.llm.provider-1.base-url}") String b1, @Value("${app.llm.provider-1.key:}") String k1,
            @Value("${app.llm.provider-1.model}") String m1, @Value("${app.llm.provider-2.base-url}") String b2,
            @Value("${app.llm.provider-2.key:}") String k2, @Value("${app.llm.provider-2.model}") String m2) {
        this.json = json;
        this.providers = List.of(new Provider(b1, k1, m1, "provider-1"), new Provider(b2, k2, m2, "provider-2"));
    }

    @Override
    public boolean available() { return providers.stream().anyMatch(Provider::configured); }

    @Override
    public Optional<String> complete(String system, String user, Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        for (int i = 0; i < providers.size(); i++) {
            Provider provider = providers.get(i);
            long left = deadline - System.nanoTime();
            if (left <= 0) break;
            if (!eligible(provider)) continue;
            int remaining = 0;
            for (int j = i; j < providers.size(); j++) if (eligible(providers.get(j))) remaining++;
            try {
                String body = json.writeValueAsString(Map.of("model", provider.model, "temperature", 0.1,
                        "max_tokens", 600, "messages", List.of(Map.of("role", "system", "content", system),
                                Map.of("role", "user", "content", user))));
                String endpoint = provider.base.endsWith("/") ? provider.base + "chat/completions" : provider.base + "/chat/completions";
                var request = HttpRequest.newBuilder(URI.create(endpoint))
                        .timeout(Duration.ofNanos(Math.max(1, left / Math.max(1, remaining))))
                        .header("Authorization", "Bearer " + provider.key).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build();
                var response = http.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 429) {
                    cooldownUntil.put(provider.name, System.currentTimeMillis() + 30_000);
                    LOG.warn("LLM {} returned HTTP 429", provider.name);
                    continue;
                }
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    LOG.warn("LLM {} returned HTTP {}", provider.name, response.statusCode());
                    continue;
                }
                try {
                    Map<?, ?> decoded = json.readValue(response.body(), Map.class);
                    if (decoded.get("choices") instanceof List<?> choices && !choices.isEmpty()
                            && choices.getFirst() instanceof Map<?, ?> choice && choice.get("message") instanceof Map<?, ?> message
                            && message.get("content") instanceof String content && !content.isBlank()) return Optional.of(content);
                    LOG.warn("LLM {} returned an unparseable response (length={})", provider.name, response.body().length());
                } catch (Exception e) {
                    LOG.warn("LLM {} returned invalid JSON (length={}, error={})", provider.name,
                            response.body().length(), e.getClass().getSimpleName());
                }
            } catch (HttpTimeoutException e) {
                cooldownUntil.put(provider.name, System.currentTimeMillis() + 15_000);
                LOG.warn("LLM {} timed out", provider.name);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                LOG.warn("LLM {} request interrupted", provider.name);
                return Optional.empty();
            } catch (Exception e) {
                cooldownUntil.put(provider.name, System.currentTimeMillis() + 15_000);
                // Exception messages and response bodies can contain credentials.
                LOG.warn("LLM {} request failed (error={})", provider.name, e.getClass().getSimpleName());
            }
        }
        return Optional.empty();
    }

    private boolean eligible(Provider provider) {
        return provider.configured() && cooldownUntil.getOrDefault(provider.name, 0L) <= System.currentTimeMillis();
    }
}

