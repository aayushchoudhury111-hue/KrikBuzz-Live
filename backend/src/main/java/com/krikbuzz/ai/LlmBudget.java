package com.krikbuzz.ai;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/** Coordinates the shared provider cooldowns and background budget across app instances. */
@Component
public class LlmBudget {
    private static final Logger LOG = LoggerFactory.getLogger(LlmBudget.class);
    private static final long MIN_INTERVAL_MS = 30_000;
    private static final String FOREGROUND = "krikbuzz:{llm}:foreground";
    private static final String COMMENTARY = "krikbuzz:{llm}:commentary:interval";
    private static final String WATERMARK = "krikbuzz:{llm}:commentary:seq";
    private static final String COOLDOWN = "krikbuzz:{llm}:cooldown:";
    private static final String USAGE = "krikbuzz:{llm}:usage:";
    private static final String NOW = "local t=redis.call('TIME'); local now=t[1]*1000+math.floor(t[2]/1000); ";
    private static final DefaultRedisScript<Long> BEGIN = script(NOW +
            "redis.call('ZADD',KEYS[1],now+30000,ARGV[1]); redis.call('PEXPIRE',KEYS[1],60000); return 1");
    private static final DefaultRedisScript<Long> GATE = script(NOW +
            "redis.call('ZREMRANGEBYSCORE',KEYS[1],'-inf',now); " +
            "if redis.call('ZCARD',KEYS[1])>0 then return 0 end; " +
            "local previous=tonumber(redis.call('GET',KEYS[3]) or '0'); " +
            "if redis.call('SET',KEYS[2],'1','NX','PX',ARGV[2]) then " +
            "redis.call('SET',KEYS[3],math.max(previous,tonumber(ARGV[1]))); return previous+1 end; return 0");
    private static final DefaultRedisScript<Long> EXTEND = script(
            "local ttl=redis.call('PTTL',KEYS[1]); if ttl<tonumber(ARGV[1]) then " +
            "redis.call('SET',KEYS[1],'1','PX',ARGV[1]); end; return 1");
    private static final DefaultRedisScript<Long> SPEND = script(
            "local t=redis.call('TIME'); local day=math.floor(t[1]/86400); " +
            "local old=tonumber(redis.call('HGET',KEYS[1],'day') or '-1'); " +
            "local n=0; if old==day then n=tonumber(redis.call('HGET',KEYS[1],'count') or '0') end; " +
            "if n>=tonumber(ARGV[1]) then return 0 end; " +
            "if ARGV[2]=='1' then local d=tonumber(redis.call('HGET',KEYS[2],'day') or '-1'); " +
            "local c=0; if d==day then c=tonumber(redis.call('HGET',KEYS[2],'count') or '0') end; " +
            "if c>=tonumber(ARGV[3]) then return 2 end; " +
            "redis.call('HSET',KEYS[2],'day',day,'count',c+1); redis.call('EXPIRE',KEYS[2],172800); end; " +
            "redis.call('HSET',KEYS[1],'day',day,'count',n+1); redis.call('EXPIRE',KEYS[1],172800); return 1");
    private final StringRedisTemplate redis;
    private final boolean shared;
    private final long intervalMs;
    private final int commentaryDailyLimit;
    private final AtomicInteger foreground = new AtomicInteger();
    private final ConcurrentHashMap<String, Long> localCooldowns = new ConcurrentHashMap<>();
    private final java.util.Map<String, long[]> localUsage = new java.util.HashMap<>();
    private long nextCommentary;
    private long lastCommentarySeq;

    public LlmBudget(StringRedisTemplate redis, @Value("${app.redis.enabled:true}") boolean shared) {
        this(redis, shared, 60_000);
    }
    public LlmBudget(StringRedisTemplate redis, boolean shared, long intervalMs) {
        this(redis, shared, intervalMs, 60, 100, 20);
    }

    @Autowired
    public LlmBudget(StringRedisTemplate redis, @Value("${app.redis.enabled:true}") boolean shared,
            @Value("${app.llm.commentary.interval-ms:60000}") long intervalMs,
            @Value("${app.llm.commentary.daily-limit:60}") int dailyLimit,
            @Value("${app.llm.provider-1.daily-limit:100}") int providerLimit,
            @Value("${app.llm.provider-1.reserve:20}") int reserve) {
        this.redis = redis; this.shared = shared;
        this.commentaryDailyLimit = Math.max(0, Math.min(dailyLimit, Math.max(0, providerLimit) - Math.max(0, reserve)));
        // Spread the allowed background calls across the UTC day.
        long paced = commentaryDailyLimit == 0 ? 86_400_000L
                : (86_400_000L + commentaryDailyLimit - 1) / commentaryDailyLimit;
        this.intervalMs = Math.max(Math.max(MIN_INTERVAL_MS, intervalMs), paced);
        LOG.info("LLM commentary budget: at most {} calls per UTC day, interval {} ms",
                commentaryDailyLimit, this.intervalMs);
    }
    public long commentaryIntervalMs() { return intervalMs; }
    private static DefaultRedisScript<Long> script(String text) {
        return new DefaultRedisScript<>(text, Long.class);
    }
    public interface Scope extends AutoCloseable { @Override void close(); }
    public Scope beginForeground() {
        foreground.incrementAndGet();
        String id = UUID.randomUUID().toString();
        if (shared) try { redis.execute(BEGIN, List.of(FOREGROUND), id); }
        catch (RuntimeException e) { LOG.warn("Could not register foreground LLM work ({})", e.getClass().getSimpleName()); }
        return () -> {
            if (shared) try { redis.opsForZSet().remove(FOREGROUND, id); }
            catch (RuntimeException e) { LOG.warn("Could not release foreground LLM work ({})", e.getClass().getSimpleName()); }
            foreground.decrementAndGet();
        };
    }
    public boolean foregroundActive() { return foreground.get() > 0; }
    public enum Spend { ALLOWED, DAILY_LIMIT, COMMENTARY_LIMIT, DISABLED, REDIS_UNAVAILABLE }

    /** Counts every outgoing HTTP attempt, including failures, against a UTC-day budget. */
    public synchronized Spend spend(String provider, boolean background, int limit, int reserve) {
        int ceiling = Math.max(0, limit - (background ? Math.max(0, reserve) : 0));
        if (ceiling == 0 || (background && commentaryDailyLimit == 0)) return Spend.DISABLED;
        if (shared) {
            try {
                Long result = redis.execute(SPEND, List.of(USAGE + provider, USAGE + provider + ":commentary"),
                        Integer.toString(ceiling), background ? "1" : "0", Integer.toString(commentaryDailyLimit));
                if (result == null) return Spend.REDIS_UNAVAILABLE;
                return result == 1 ? Spend.ALLOWED : result == 2 ? Spend.COMMENTARY_LIMIT : Spend.DAILY_LIMIT;
            }
            catch (RuntimeException e) {
                LOG.warn("LLM {} Redis budget unavailable ({}); skipping request", provider, e.getClass().getSimpleName());
                return Spend.REDIS_UNAVAILABLE;
            }
        }
        long day = java.time.Instant.now().getEpochSecond() / 86400;
        long[] usage = localUsage.computeIfAbsent(provider, k -> new long[] {day, 0});
        if (usage[0] != day) { usage[0] = day; usage[1] = 0; }
        if (usage[1] >= ceiling) return Spend.DAILY_LIMIT;
        if (background) {
            long[] comments = localUsage.computeIfAbsent(provider + ":commentary", k -> new long[] {day, 0});
            if (comments[0] != day) { comments[0] = day; comments[1] = 0; }
            if (comments[1] >= commentaryDailyLimit) return Spend.COMMENTARY_LIMIT;
            comments[1]++;
        }
        usage[1]++;
        return Spend.ALLOWED;
    }
    /** Returns the previous reserved sequence, or -1 when no slot is available. */
    public synchronized long reserveCommentary(long seq) {
        if (foregroundActive() || commentaryDailyLimit == 0) return -1;
        if (shared) {
            try {
                Long result = redis.execute(GATE, List.of(FOREGROUND, COMMENTARY, WATERMARK),
                        Long.toString(seq), Long.toString(intervalMs));
                return result == null || result == 0 ? -1 : result - 1;
            }
            catch (RuntimeException e) {
                LOG.warn("Commentary budget unavailable ({}); keeping template", e.getClass().getSimpleName());
                return -1;
            }
        }
        long now = System.currentTimeMillis();
        if (now < nextCommentary) return -1;
        long previous = lastCommentarySeq;
        lastCommentarySeq = Math.max(lastCommentarySeq, seq);
        nextCommentary = now + intervalMs;
        return previous;
    }
    public void coolDown(String provider, Duration duration) {
        long ms = Math.max(1000, duration.toMillis());
        long until = System.currentTimeMillis() + ms;
        localCooldowns.merge(provider, until, Math::max);
        if (shared) try { redis.execute(EXTEND, List.of(COOLDOWN + provider), Long.toString(ms)); }
        catch (RuntimeException e) { LOG.warn("Could not share {} cooldown ({})", provider, e.getClass().getSimpleName()); }
    }
    public boolean coolingDown(String provider) {
        if (localCooldowns.getOrDefault(provider, 0L) > System.currentTimeMillis()) return true;
        if (shared) try { return Boolean.TRUE.equals(redis.hasKey(COOLDOWN + provider)); }
        catch (RuntimeException e) { return false; }
        return false;
    }
}
