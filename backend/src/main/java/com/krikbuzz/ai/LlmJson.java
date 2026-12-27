package com.krikbuzz.ai;

import java.util.*;
import java.util.function.Predicate;
import tools.jackson.databind.ObjectMapper;

/** Extracts a complete JSON value from fenced or annotated model output. */
final class LlmJson {
    private LlmJson() {}

    static Optional<Object> extract(String raw, ObjectMapper json, Predicate<Object> shape) {
        if (raw == null || raw.length() > 100_000) return Optional.empty();
        for (int start = 0; start < raw.length(); start++) {
            char first = raw.charAt(start);
            if (first != '[' && first != '{') continue;
            Deque<Character> stack = new ArrayDeque<>();
            boolean quoted = false, escaped = false;
            for (int end = start; end < raw.length(); end++) {
                char c = raw.charAt(end);
                if (quoted) {
                    if (escaped) escaped = false;
                    else if (c == '\\') escaped = true;
                    else if (c == '"') quoted = false;
                    continue;
                }
                if (c == '"') quoted = true;
                else if (c == '[') stack.push(']');
                else if (c == '{') stack.push('}');
                else if (c == ']' || c == '}') {
                    if (stack.isEmpty() || stack.pop() != c) break;
                    if (stack.isEmpty()) {
                        try {
                            Object value = json.readValue(raw.substring(start, end + 1), Object.class);
                            if (shape.test(value)) return Optional.of(value);
                        } catch (RuntimeException ignored) { }
                        break;
                    }
                }
            }
        }
        return Optional.empty();
    }

    static List<CommentaryWorker.Line> commentaryLines(String raw, ObjectMapper json) {
        Optional<Object> value = extract(raw, json, o -> lineArray(o) != null);
        if (value.isEmpty()) return List.of();
        List<?> rows = lineArray(value.get());
        List<CommentaryWorker.Line> result = new ArrayList<>();
        for (Object row : rows) {
            if (row instanceof Map<?,?> m && m.get("seq") instanceof Number n
                    && n.doubleValue() == n.longValue() && m.get("text") instanceof String text)
                result.add(new CommentaryWorker.Line(n.longValue(), text));
        }
        return result;
    }
    private static List<?> lineArray(Object o) {
        if (o instanceof List<?> list && list.stream().anyMatch(v -> v instanceof Map<?,?> m
                && m.containsKey("seq") && m.containsKey("text"))) return list;
        if (o instanceof Map<?,?> m) {
            for (String key : List.of("lines", "commentary", "items", "highlights")) {
                if (m.get(key) instanceof List<?> list && lineArray(list) != null) return list;
            }
            if (m.containsKey("seq") && m.containsKey("text")) return List.of(m);
        }
        return null;
    }
}
