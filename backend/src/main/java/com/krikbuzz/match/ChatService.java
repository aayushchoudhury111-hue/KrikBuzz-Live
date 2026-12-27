package com.krikbuzz.match;

import com.krikbuzz.auth.UserRepository;
import com.krikbuzz.realtime.LiveHub;
import java.time.Instant;
import java.util.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ChatService {
    private static final DefaultRedisScript<Long> RATE_SCRIPT = new DefaultRedisScript<>(
            "redis.call('ZREMRANGEBYSCORE',KEYS[1],0,ARGV[1]-10000); "
            + "local n=redis.call('ZCARD',KEYS[1]); if n>=5 then return 0 end; "
            + "redis.call('ZADD',KEYS[1],ARGV[1],ARGV[2]); redis.call('PEXPIRE',KEYS[1],10000); return 1",
            Long.class);
    private final ChatRepository chats;
    private final UserRepository users;
    private final MatchRepository matches;
    private final StringRedisTemplate redis;
    private final ModerationPolicy moderation;
    private final LiveHub hub;

    public ChatService(ChatRepository chats, UserRepository users, MatchRepository matches,
                       StringRedisTemplate redis, ModerationPolicy moderation, LiveHub hub) {
        this.chats=chats; this.users=users; this.matches=matches; this.redis=redis;
        this.moderation=moderation; this.hub=hub;
    }

    @Transactional(readOnly=true)
    public Map<String,Object> list(String match) {
        if (!matches.existsById(match)) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Match not found");
        var rows=chats.findTop50ByMatchIdAndStatusOrderByCreatedAtDesc(match,"VISIBLE");
        Collections.reverse(rows);
        return Map.of("messages",rows.stream().map(this::wire).toList());
    }

    // Repository operations use their own short transactions. The provider call holds no transaction.
    @Transactional(propagation=Propagation.NOT_SUPPORTED)
    public Map<String,Object> post(String match,String email,String text) {
        if (!matches.existsById(match)) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Match not found");
        if (text==null || text.isBlank() || text.length()>280)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Message must be 1-280 characters");
        var user=users.findByEmail(email).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Login required"));
        try {
            Long ok=redis.execute(RATE_SCRIPT,List.of("krikbuzz:chat-rate:"+user.id),
                    String.valueOf(System.currentTimeMillis()),UUID.randomUUID().toString());
            if (ok==null || ok==0)
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"RATE_LIMITED: try again shortly");
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Chat rate limiter unavailable");
        }
        String normalized=text.trim();
        if (moderation.blocked(normalized))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"BLOCKED: message was not accepted");
        var saved=chats.save(new ChatMessage(match,user.id,normalized));
        var wire=wire(saved);
        hub.broadcast(match,Map.of("type","chat","message",wire));
        return wire;
    }

    private Map<String,Object> wire(ChatMessage chat) {
        var user=users.findById(chat.userId).orElse(null);
        return Map.of("id",chat.id,"matchId",chat.matchId,"userId",chat.userId,
                "name",user==null?"Fan":user.name,"text",chat.text,
                "createdAt",chat.createdAt==null?Instant.now().toString():chat.createdAt.toString());
    }
}
