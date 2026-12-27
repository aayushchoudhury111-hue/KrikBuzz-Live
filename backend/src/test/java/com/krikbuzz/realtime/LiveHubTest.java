package com.krikbuzz.realtime;

import com.krikbuzz.match.BallRepository;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class LiveHubTest {
    @Test void localBallIsSentBeforeRedisReturnsAndOwnEchoIsIgnored() throws Exception {
        var redis = mock(StringRedisTemplate.class);
        var hub = new LiveHub(mock(BallRepository.class), new ObjectMapper(), redis, true);
        var session = mock(WebSocketSession.class);
        when(session.getUri()).thenReturn(URI.create("ws://localhost/ws?matchId=demo&since=0"));
        when(session.getId()).thenReturn("test");
        when(session.isOpen()).thenReturn(true);
        var sent = new CountDownLatch(1);
        doAnswer(call -> { sent.countDown(); return null; }).when(session).sendMessage(any());
        var envelope = new AtomicReference<String>();
        doAnswer(call -> {
            envelope.set((String) call.getArgument(1));
            assertTrue(sent.await(3, TimeUnit.SECONDS), "local delivery must not wait for Redis");
            return 1L;
        }).when(redis).convertAndSend(eq("match:demo"), any());
        hub.afterConnectionEstablished(session);
        try {
            hub.publish(Map.of("type", "ball", "matchId", "demo", "seq", 1L), 10);
            assertNotNull(envelope.get());
            var echo = mock(Message.class);
            when(echo.getChannel()).thenReturn("match:demo".getBytes(StandardCharsets.UTF_8));
            when(echo.getBody()).thenReturn(envelope.get().getBytes(StandardCharsets.UTF_8));
            hub.onMessage(echo, null);
            verify(session, times(1)).sendMessage(any());
        } finally {
            hub.afterConnectionClosed(session, CloseStatus.NORMAL);
        }
    }
}
