package com.krikbuzz.ai;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

class ProviderChainTest {
    @Test void commentaryNeverUsesGroqAndItsCooldownDoesNotBlockAsk() throws Exception {
        var gemini=new AtomicInteger();
        var groq=new AtomicInteger();
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/gemini/chat/completions", exchange->{
            int attempt=gemini.incrementAndGet();
            if(attempt==1) {
                exchange.getResponseHeaders().set("Retry-After","600");
                exchange.sendResponseHeaders(429,-1);
            } else {
                byte[] body="{\"choices\":[{\"message\":{\"content\":\"gemini\"}}]}"
                        .getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200,body.length); exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.createContext("/groq/chat/completions", exchange->{
            groq.incrementAndGet();
            byte[] body="{\"choices\":[{\"message\":{\"content\":\"groq\"}}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,body.length); exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String base="http://127.0.0.1:"+server.getAddress().getPort();
            var chain=new ProviderChain(new ObjectMapper(),new LlmBudget(null,false),
                    base+"/gemini","fake","model",base+"/groq","fake","model",100,20,100,20);
            assertTrue(chain.complete(LlmClient.Purpose.COMMENTARY,"system","user",Duration.ofSeconds(3)).isEmpty());
            assertEquals(0,groq.get());
            assertFalse(chain.available(LlmClient.Purpose.COMMENTARY));
            assertEquals("groq",chain.complete(LlmClient.Purpose.ASK,"system","user",Duration.ofSeconds(3)).orElseThrow());
            assertEquals(1,gemini.get());
            // Simulate Groq exhaustion and verify Gemini remains eligible for foreground.
            var budget=new LlmBudget(null,false);
            budget.coolDown("Groq",Duration.ofMinutes(10));
            budget.coolDown("Gemini:commentary",Duration.ofMinutes(10));
            var fallback=new ProviderChain(new ObjectMapper(),budget,
                    base+"/gemini","fake","model",base+"/groq","fake","model",100,20,100,20);
            assertEquals("gemini",fallback.complete(LlmClient.Purpose.ASK,"system","user",Duration.ofSeconds(3)).orElseThrow());
            assertEquals(2,gemini.get());
        } finally { server.stop(0); }
    }
}
