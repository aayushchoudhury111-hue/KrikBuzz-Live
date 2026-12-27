package com.krikbuzz.realtime;

import com.krikbuzz.match.BallEntity;
import com.krikbuzz.match.BallRepository;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.adapter.standard.StandardWebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.ObjectMapper;

@Component
public class LiveHub extends TextWebSocketHandler implements MessageListener {
    private static final Logger LOG = LoggerFactory.getLogger(LiveHub.class);
    private final BallRepository balls;
    private final ObjectMapper json;
    private final StringRedisTemplate redis;
    private final boolean redisEnabled;
    private final String instanceId = UUID.randomUUID().toString();
    private final ConcurrentMap<String, Set<Client>> clients = new ConcurrentHashMap<>();

    // A Redis envelope carries timing data internally. Clients receive only payload.
    private record Outbound(String payload, long seq, long saveMs, long publishedAt,
                            long receivedAt, AtomicBoolean logged) { }

    private final class Client {
        final String match;
        final WebSocketSession session;
        final Long since;
        final ArrayBlockingQueue<Outbound> queue = new ArrayBlockingQueue<>(2048);
        final AtomicBoolean stopped = new AtomicBoolean();
        volatile Thread sender;
        long sent;

        Client(String match, WebSocketSession session, Long since) {
            this.match = match;
            this.session = session;
            this.since = since;
            this.sent = since == null ? 0 : since;
        }

        void enqueue(Outbound event) {
            if (!stopped.get() && !queue.offer(event)) stop();
        }

        void stop() {
            if (stopped.compareAndSet(false, true)) {
                Thread thread = sender;
                if (thread != null) thread.interrupt();
                Thread.startVirtualThread(() -> closeSession(session));
            }
        }

        void run() {
            try {
                if (since == null) {
                    BallEntity latest = balls.findTopByMatchIdOrderBySeqDesc(match);
                    sent = latest == null ? 0 : latest.seq;
                } else {
                    for (BallEntity ball : balls.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(match, since)) {
                        if (stopped.get()) return;
                        sendBall(ball.seq, json.writeValueAsString(wire(ball)), null);
                    }
                }
                while (!stopped.get()) {
                    Outbound event = queue.take();
                    if (event.seq >= 0) {
                        if (event.seq <= sent) continue;
                        if (event.seq > sent + 1) {
                            for (BallEntity ball : balls.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(match, sent)) {
                                if (ball.seq >= event.seq) break;
                                sendBall(ball.seq, json.writeValueAsString(wire(ball)), null);
                            }
                        }
                        sendBall(event.seq, event.payload, event);
                    } else {
                        sendText(event.payload);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                LOG.debug("WebSocket sender stopped for {}", match, e);
            } finally {
                stopped.set(true);
                remove(this);
                closeSession(session);
            }
        }

        void sendBall(long seq, String payload, Outbound event) throws Exception {
            if (seq <= sent) return;
            long start = System.nanoTime();
            sendText(payload);
            long sendMs = (System.nanoTime() - start) / 1_000_000;
            sent = seq;
            if (event != null && event.saveMs >= 0 && event.logged.compareAndSet(false, true)) {
                long publishMs = Math.max(0, event.receivedAt - event.publishedAt);
                long queueMs = Math.max(0, System.currentTimeMillis() - event.receivedAt - sendMs);
                LOG.info("ball match={} seq={} saveMs={} publishMs={} sendMs={} queueMs={}",
                        match, seq, event.saveMs, publishMs, sendMs, queueMs);
            }
        }

        void sendText(String payload) throws Exception {
            if (!session.isOpen()) throw new IllegalStateException("Socket closed");
            if (session instanceof StandardWebSocketSession standard) {
                CompletableFuture<Void> sent = new CompletableFuture<>();
                standard.getNativeSession().getAsyncRemote().sendText(payload, result -> {
                    if (result.isOK()) sent.complete(null);
                    else sent.completeExceptionally(result.getException());
                });
                sent.get(6, TimeUnit.SECONDS);
            } else {
                session.sendMessage(new TextMessage(payload));
            }
        }
    }

    public LiveHub(BallRepository balls, ObjectMapper json, StringRedisTemplate redis,
                   @Value("${app.redis.enabled:true}") boolean redisEnabled) {
        this.balls = balls;
        this.json = json;
        this.redis = redis;
        this.redisEnabled = redisEnabled;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String query = session.getUri() == null ? null : session.getUri().getQuery();
        String match = param(query, "matchId");
        if (match == null) match = "demo";
        Long since = null;
        String rawSince = param(query, "since");
        if (rawSince != null) {
            try { since = Long.parseLong(rawSince); } catch (NumberFormatException ignored) { since = 0L; }
        }
        if (session instanceof StandardWebSocketSession standard && standard.getNativeSession() != null) {
            standard.getNativeSession().getAsyncRemote().setSendTimeout(5000L);
        }
        Client client = new Client(match, session, since);
        clients.computeIfAbsent(match, ignored -> ConcurrentHashMap.newKeySet()).add(client);
        client.sender = Thread.ofVirtual().name("krikbuzz-socket-" + session.getId()).start(client::run);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        for (Set<Client> group : clients.values()) {
            for (Client client : group) {
                if (client.session.getId().equals(session.getId())) client.stop();
            }
        }
    }

    private void remove(Client client) {
        clients.computeIfPresent(client.match, (key, group) -> {
            group.remove(client);
            return group.isEmpty() ? null : group;
        });
    }

    private void closeSession(WebSocketSession session) {
        try { if (session.isOpen()) session.close(CloseStatus.SESSION_NOT_RELIABLE); } catch (Exception ignored) { }
    }

    public void publish(Map<String, Object> ball, long saveMs) {
        long publishedAt = System.currentTimeMillis();
        try {
            String payload = json.writeValueAsString(ball);
            long seq = ((Number) ball.get("seq")).longValue();
            String match = String.valueOf(ball.get("matchId"));
            String envelope = json.writeValueAsString(Map.of("ballPayload", payload, "seq", seq,
                    "saveMs", saveMs, "publishedAt", publishedAt, "origin", instanceId));
            // Local sockets need not wait for a Redis publish and subscription round trip.
            // Per-client sequence tracking still handles overlap with replay.
            receive(match, envelope, false);
            if (redisEnabled) {
                try {
                    redis.convertAndSend("match:" + match, envelope);
                } catch (Exception e) {
                    LOG.warn("Redis ball publish failed for {} seq {}; local delivery already queued", match, seq, e);
                }
            }
        } catch (Exception e) {
            LOG.error("Could not publish ball {}", ball.get("seq"), e);
        }
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        receive(new String(message.getChannel(), java.nio.charset.StandardCharsets.UTF_8),
                new String(message.getBody(), java.nio.charset.StandardCharsets.UTF_8), true);
    }

    public void broadcast(String match, Map<String, Object> message) {
        try {
            String payload = json.writeValueAsString(message);
            if (redisEnabled) redis.convertAndSend("match:" + match, payload);
            else receive(match, payload, false);
        } catch (Exception e) {
            LOG.warn("Could not broadcast {} for {}", message.get("type"), match, e);
        }
    }

    private void receive(String channel, String payload, boolean fromRedis) {
        long receivedAt = System.currentTimeMillis();
        String match = channel.startsWith("match:") ? channel.substring(6) : channel;
        try {
            Map<?, ?> message = json.readValue(payload, Map.class);
            if (fromRedis && instanceId.equals(message.get("origin"))) return;
            Outbound event;
            if (message.get("ballPayload") instanceof String ballPayload && message.get("seq") instanceof Number seq
                    && message.get("saveMs") instanceof Number save && message.get("publishedAt") instanceof Number published) {
                event = new Outbound(ballPayload, seq.longValue(), save.longValue(), published.longValue(), receivedAt, new AtomicBoolean());
            } else {
                long seq = "ball".equals(message.get("type")) && message.get("seq") instanceof Number n ? n.longValue() : -1;
                event = new Outbound(payload, seq, -1, 0, receivedAt, new AtomicBoolean());
            }
            Set<Client> recipients = clients.getOrDefault(match, Set.of());
            if (recipients.isEmpty() && event.saveMs >= 0) {
                LOG.info("ball match={} seq={} saveMs={} publishMs={} sendMs=0 queueMs=0 clients=0",
                        match, event.seq, event.saveMs, Math.max(0, receivedAt - event.publishedAt));
            }
            for (Client client : recipients) client.enqueue(event);
        } catch (Exception e) {
            LOG.warn("Could not decode event for {}", match, e);
        }
    }

    public boolean hasClients() {
        return clients.values().stream().flatMap(Collection::stream)
                .anyMatch(client -> !client.stopped.get() && client.session.isOpen());
    }
    public boolean hasClients(String match) {
        return clients.getOrDefault(match, Set.of()).stream()
                .anyMatch(client -> !client.stopped.get() && client.session.isOpen());
    }

    @Scheduled(fixedRate = 20000)
    public void heartbeat() {
        String ping = "{\"type\":\"ping\"}";
        Outbound event = new Outbound(ping, -1, -1, 0, 0, new AtomicBoolean());
        for (Set<Client> group : clients.values()) for (Client client : group) client.enqueue(event);
    }

    public Map<String, Object> wire(BallEntity b) {
        Map<String, Object> ball = new LinkedHashMap<>();
        ball.put("type", "ball");
        ball.put("seq", b.seq);
        ball.put("matchId", b.matchId);
        ball.put("game", b.game);
        ball.put("innings", b.innings);
        ball.put("over", b.overNo);
        ball.put("ballInOver", b.ballInOver);
        ball.put("striker", b.striker);
        ball.put("nonStriker", b.nonStriker);
        ball.put("bowler", b.bowler);
        ball.put("runsBat", b.runsBat);
        ball.put("extras", b.extras);
        ball.put("extraType", b.extraType);
        ball.put("legal", b.legal);
        ball.put("wicket", b.wicketType);
        Map<String, Object> score = new LinkedHashMap<>();
        score.put("runs", b.runsTotal);
        score.put("wickets", b.wicketsTotal);
        score.put("legalBalls", b.legalBallsTotal);
        score.put("overs", b.legalBallsTotal / 6 + "." + b.legalBallsTotal % 6);
        score.put("runRate", b.legalBallsTotal == 0 ? 0 : Math.round(b.runsTotal * 600.0 / b.legalBallsTotal) / 100.0);
        score.put("target", b.target);
        ball.put("score", score);
        ball.put("commentary", b.commentary);
        ball.put("commentarySource", b.commentarySource);
        ball.put("createdAt", b.createdAt.toString());
        com.krikbuzz.match.BallStateWire.add(ball,b);
        return ball;
    }

    private String param(String query, String key) {
        if (query == null) return null;
        for (String part : query.split("&")) {
            String[] pair = part.split("=", 2);
            if (pair.length == 2 && pair[0].equals(key)) return pair[1];
        }
        return null;
    }
}

