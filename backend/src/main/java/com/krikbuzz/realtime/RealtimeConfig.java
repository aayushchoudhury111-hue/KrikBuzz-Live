package com.krikbuzz.realtime;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.scheduling.annotation.EnableAsync;

@Configuration @EnableWebSocket @EnableAsync
public class RealtimeConfig implements WebSocketConfigurer {
 private final LiveHub hub;
 public RealtimeConfig(LiveHub hub){this.hub=hub;}
 @Override public void registerWebSocketHandlers(WebSocketHandlerRegistry registry){registry.addHandler(hub,"/ws").setAllowedOriginPatterns("*");}
 @Bean RedisMessageListenerContainer liveRedisListener(RedisConnectionFactory f,LiveHub hub,@Value("${app.redis.enabled:true}") boolean enabled){var c=new RedisMessageListenerContainer();if(enabled){c.setConnectionFactory(f);c.addMessageListener(hub,new ChannelTopic("match:demo"));}return c;}
}
