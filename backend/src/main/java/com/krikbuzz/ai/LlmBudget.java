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
    private static final long MIN_INTERVAL_MS = 120_000;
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
            "if tonumber(ARGV[1])<=previous then return 0 end; " +
            "if redis.call('SET',KEYS[2],'1','NX','PX',ARGV[2]) then " +
            "redis.call('SET',KEYS[3],ARGV[1]); return previous+1 end; return 0");
    private static final DefaultRedisScript<Long> EXTEND = script(
            "local ttl=redis.call('PTTL',KEYS[1]); if ttl<tonumber(ARGV[1]) then " +
            "redis.call('SET',KEYS[1],'1','PX',ARGV[1]); end; return 1");
    private static final DefaultRedisScript<Long> SPEND = script(
            "local t=redis.call('TIME'); local day=math.floor(t[1]/86400); " +
            "local old=tonumber(redis.call('HGET',KEYS[1],'day') or '-1'); " +
            "local n=0; if old==day then n=tonumber(redis.call('HGET',KEYS[1],'count') or '0') end; " +
            "if n>=tonumber(ARGV[1]) then return 0 end; " +
            "redis.call('HSET',KEYS[1],'day',day,'count',n+1); redis.call('EXPIRE',KEYS[1],172800); return 1");
    private final StringRedisTemplate redis;
    private final boolean shared;
    private final long intervalMs;
    private final AtomicInteger foreground = new AtomicInteger();
    private final ConcurrentHashMap<String, Long> localCooldowns = new ConcurrentHashMap<>();
    private final java.util.Map<String, long[]> localUsage = new java.util.HashMap<>();
    private long nextCommentary;
    private long lastCommentarySeq;

    public LlmBudget(StringRedisTemplate redis, @Value("${app.redis.enabled:true}") boolean shared) {
        this(redis, shared, MIN_INTERVAL_MS);
    }
    @Autowired
    public LlmBudget(StringRedisTemplate redis, @Value("${app.redis.enabled:true}") boolean shared,
            @Value("${app.llm.commentary.interval-ms:120000}") long intervalMs) {
        this.redis = redis; this.shared = shared;
        this.intervalMs = Math.max(MIN_INTERVAL_MS, intervalMs);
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
    /** Counts every outgoing HTTP attempt, including failures, against a UTC-day budget. */
    public synchronized boolean trySpend(String provider, boolean background, int limit, int reserve) {
        int ceiling = Math.max(0, limit - (background ? Math.max(0, reserve) : 0));
        if (ceiling == 0) return false;
        if (shared) {
            try { return Long.valueOf(1).equals(redis.execute(SPEND, List.of(USAGE + provider), Integer.toString(ceiling))); }
            catch (RuntimeException e) {
                LOG.warn("Cannot reserve {} request budget ({}); skipping request", provider, e.getClass().getSimpleName());
                return false;
            }
        }
        long day = java.time.Instant.now().getEpochSecond() / 86400;
        long[] usage = localUsage.computeIfAbsent(provider, k -> new long[] {day, 0});
        if (usage[0] != day) { usage[0] = day; usage[1] = 0; }
        if (usage[1] >= ceiling) return false;
        usage[1]++;
        return true;
    }
    /** Returns the previous reserved sequence, or -1 when no slot is available. */
    public synchronized long reserveCommentary(long seq) {
        if (foregroundActive()) return -1;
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
        if (now < nextCommentary || seq <= lastCommentarySeq) return -1;
        long previous = lastCommentarySeq;
        lastCommentarySeq = seq;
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
