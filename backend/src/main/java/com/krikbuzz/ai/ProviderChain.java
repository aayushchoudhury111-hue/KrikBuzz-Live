package com.krikbuzz.ai;

import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class ProviderChain implements LlmClient {
    private static final Logger LOG = LoggerFactory.getLogger(ProviderChain.class);
    private record Provider(String base, String key, String model, String name, int dailyLimit, int reserve) {
        boolean configured() { return key != null && !key.isBlank(); }
    }
    private final List<Provider> providers;
    private final ObjectMapper json;
    private final LlmBudget budget;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public ProviderChain(ObjectMapper json, LlmBudget budget,
            @Value("${app.llm.provider-1.base-url}") String b1, @Value("${app.llm.provider-1.key:}") String k1,
            @Value("${app.llm.provider-1.model}") String m1, @Value("${app.llm.provider-2.base-url}") String b2,
            @Value("${app.llm.provider-2.key:}") String k2, @Value("${app.llm.provider-2.model}") String m2,
            @Value("${app.llm.provider-1.daily-limit:100}") int limit1, @Value("${app.llm.provider-1.reserve:20}") int reserve1,
            @Value("${app.llm.provider-2.daily-limit:100}") int limit2, @Value("${app.llm.provider-2.reserve:20}") int reserve2) {
        this.json = json; this.budget = budget;
        this.providers = List.of(new Provider(b1, k1, m1, "Gemini", limit1, reserve1),
                new Provider(b2, k2, m2, "Groq", limit2, reserve2));
    }
    private List<Provider> route(Purpose purpose) {
        return purpose == Purpose.COMMENTARY ? List.of(providers.getFirst())
                : List.of(providers.get(1), providers.getFirst());
    }
    private String cooldownKey(Provider p, Purpose purpose) {
        return purpose == Purpose.COMMENTARY ? p.name + ":commentary" : p.name;
    }
    private boolean eligible(Provider p, Purpose purpose) {
        return p.configured() && !budget.coolingDown(cooldownKey(p, purpose))
                && (purpose != Purpose.COMMENTARY || !budget.coolingDown(p.name));
    }
    @Override public boolean available() { return available(Purpose.FOREGROUND); }
    @Override public boolean available(Purpose purpose) {
        return route(purpose).stream().anyMatch(p -> eligible(p, purpose));
    }

    @Override public Optional<String> complete(String system, String user, Duration timeout) {
        return complete(Purpose.ASK, system, user, timeout);
    }
    @Override public Optional<String> complete(Purpose purpose, String system, String user, Duration timeout) {
        if (purpose == Purpose.COMMENTARY) return request(purpose, system, user, timeout);
        try (var scope = budget.beginForeground()) {
            return request(purpose, system, user, timeout);
        }
    }
    private Optional<String> request(Purpose purpose, String system, String user, Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        List<Provider> route = route(purpose);
        for (int i = 0; i < route.size(); i++) {
            Provider p = route.get(i);
            long left = deadline - System.nanoTime();
            if (left <= 0 || (purpose == Purpose.COMMENTARY && budget.foregroundActive())) break;
            if (!eligible(p, purpose)) {
                LOG.info("LLM {} skipped ({}, {})", p.name, purpose, p.configured() ? "cooldown" : "not configured");
                continue;
            }
            int remaining = 0;
            for (int j = i; j < route.size(); j++) if (eligible(route.get(j), purpose)) remaining++;
            try {
                String body = json.writeValueAsString(Map.of("model", p.model, "temperature", 0.1,
                        "max_tokens", purpose == Purpose.COMMENTARY ? 4096 : 600,
                        "messages", List.of(Map.of("role", "system", "content", system),
                                Map.of("role", "user", "content", user))));
                String endpoint = p.base.endsWith("/") ? p.base + "chat/completions" : p.base + "/chat/completions";
                var request = HttpRequest.newBuilder(URI.create(endpoint))
                        .timeout(Duration.ofNanos(Math.max(1, left / Math.max(1, remaining))))
                        .header("Authorization", "Bearer " + p.key).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build();
                if (purpose == Purpose.COMMENTARY && budget.foregroundActive()) return Optional.empty();
                LlmBudget.Spend spend = budget.spend(p.name, purpose == Purpose.COMMENTARY, p.dailyLimit, p.reserve);
                if (spend != LlmBudget.Spend.ALLOWED) {
                    LOG.warn("LLM {} skipped: budget {} ({})", p.name, spend, purpose);
                    continue;
                }
                LOG.info("LLM {} attempt ({})", p.name, purpose);
                var response = http.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 429) {
                    Duration wait = retryAfter(response.headers().firstValue("Retry-After").orElse(null), Instant.now());
                    budget.coolDown(cooldownKey(p, purpose), wait);
                    LOG.warn("LLM {} returned 429, cooling down for {} seconds ({})", p.name, wait.toSeconds(), purpose);
                } else if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    LOG.warn("LLM {} returned HTTP {} ({})", p.name, response.statusCode(), purpose);
                } else {
                    Map<?, ?> decoded = json.readValue(response.body(), Map.class);
                    if (decoded.get("choices") instanceof List<?> choices && !choices.isEmpty()
                            && choices.getFirst() instanceof Map<?, ?> choice && choice.get("message") instanceof Map<?, ?> message
                            && message.get("content") instanceof String content && !content.isBlank()) {
                        LOG.info("LLM {} answered ({})", p.name, purpose);
                        return Optional.of(content);
                    }
                    LOG.warn("LLM {} returned an unparseable response ({})", p.name, purpose);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt(); LOG.warn("LLM {} interrupted ({})", p.name, purpose);
                return Optional.empty();
            } catch (Exception e) {
                // Provider bodies and exception messages may contain credentials.
                LOG.warn("LLM {} failed ({}, {})", p.name, purpose, e.getClass().getSimpleName());
                budget.coolDown(cooldownKey(p, purpose), Duration.ofSeconds(15));
            }
            // Commentary never falls back to the foreground provider.
            if (purpose == Purpose.COMMENTARY) return Optional.empty();
        }
        return Optional.empty();
    }
    static Duration retryAfter(String header, Instant now) {
        if (header != null) try {
            long seconds = Long.parseLong(header.trim());
            if (seconds >= 0 && seconds <= 31_536_000) return Duration.ofSeconds(Math.max(1, seconds));
        } catch (NumberFormatException ignored) { }
        if (header != null) try {
            Instant until = ZonedDateTime.parse(header.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            Duration d = Duration.between(now, until);
            if (!d.isNegative() && !d.isZero() && d.compareTo(Duration.ofDays(365)) <= 0) return d;
        } catch (DateTimeException ignored) { }
        return Duration.ofMinutes(10);
    }
}
