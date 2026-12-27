package com.krikbuzz.sim;

import com.krikbuzz.match.BallEntity;
import com.krikbuzz.match.BallWriter;
import com.krikbuzz.match.MatchState;
import com.krikbuzz.match.MatchStateRepository;
import com.krikbuzz.realtime.LiveHub;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SimulatorService {
    private static final DefaultRedisScript<Long> LOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('GET',KEYS[1])==ARGV[1] then redis.call('PEXPIRE',KEYS[1],ARGV[2]); return 1 end; "
            + "if redis.call('SET',KEYS[1],ARGV[1],'NX','PX',ARGV[2]) then return 1 end; return 0", Long.class);
    private static final String[][] TEMPLATES = {
        {"Dot ball, neatly defended.", "No run from that delivery.", "A quiet ball to close the gap."},
        {"One run, worked into the field.", "They take a quick single.", "A single keeps the strike moving."},
        {"Two runs, well placed.", "They come back for two.", "A pair added to the total."},
        {"Three runs, excellent running.", "They hustle back for three.", "Three taken into the deep."},
        {"FOUR! Crunched to the rope.", "FOUR! A clean boundary.", "FOUR! Finds the gap."},
        {"SIX! Sent over the boundary.", "SIX! What a strike.", "SIX! Clears the ropes with ease."},
        {"Wicket! The batter is out.", "Wicket falls on that delivery.", "The bowler gets a wicket."},
        {"Wide, extra runs added.", "Too wide, the batter leaves it.", "A wide gives the batting side one extra."},
        {"No-ball, one extra to the total.", "A no-ball gives a bonus run.", "Overstepped, and one extra added."}
    };

    private final MatchStateRepository states;
    private final LiveHub hub;
    private final MatchPostCommitWorker worker;
    private final StringRedisTemplate redis;
    private final boolean redisEnabled;
    private final int interval;
    private final Random random = new Random();
    private final String leaderToken = UUID.randomUUID().toString();

    private final BallWriter ballWriter;

    public SimulatorService(MatchStateRepository states, BallWriter ballWriter, LiveHub hub, MatchPostCommitWorker worker,
                            StringRedisTemplate redis, @Value("${app.redis.enabled:true}") boolean redisEnabled,
                            @Value("${app.sim-interval-ms:2500}") int interval) {
        this.states = states;
        this.ballWriter = ballWriter;
        this.hub = hub;
        this.worker = worker;
        this.redis = redis;
        this.redisEnabled = redisEnabled;
        this.interval = Math.min(3000, Math.max(250, interval));
    }

    public static int scheduleDelay(int configured) { return Math.min(3000, Math.max(250, configured)); }

    @Scheduled(fixedDelayString = "#{T(com.krikbuzz.sim.SimulatorService).scheduleDelay(${app.sim-interval-ms:2500})}")
    @Transactional
    public void tick() {
        if (redisEnabled) {
            try {
                Long elected = redis.execute(LOCK_SCRIPT, List.of("krikbuzz:sim:leader"),
                        leaderToken, String.valueOf(Math.max(4000, interval * 2L)));
                if (!Long.valueOf(1).equals(elected)) return;
            } catch (Exception e) {
                return;
            }
        }
        MatchState state = states.locked("demo").orElse(null);
        if (state != null && state.running) deliver(state);
    }

    @Transactional
    public long step(String id, int count) {
        if (count < 1 || count > 1000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "count must be 1..1000");
        MatchState state = states.locked(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Match not found"));
        for (int i = 0; i < count && state.running; i++) deliver(state);
        return state.lastSeq;
    }

    private void deliver(MatchState state) {
        int roll = random.nextInt(20);
        int bat = roll < 8 ? new int[]{0, 1, 2, 3, 4, 6, 0, 1}[roll] : 0;
        int extra = roll == 8 || roll == 9 ? 1 : 0;
        String type = roll == 8 ? "wide" : roll == 9 ? "no-ball" : null;
        boolean legal = extra == 0;
        String wicket = roll >= 10 && roll < 13 ? new String[]{"bowled", "caught", "lbw"}[roll - 10] : null;
        int total = bat + extra;
        state.runs += total;
        state.legalBalls += legal ? 1 : 0;
        if (wicket != null) state.wickets++;

        BallEntity ball = new BallEntity();
        ball.matchId = state.matchId;
        ball.seq = ++state.lastSeq;
        ball.game = state.game;
        ball.innings = state.innings;
        ball.overNo = DeliveryRules.over(state.legalBalls - (legal ? 1 : 0));
        ball.ballInOver = DeliveryRules.ballInOver(state.legalBalls - (legal ? 1 : 0));
        ball.striker = state.striker;
        ball.nonStriker = state.nonStriker;
        ball.bowler = state.bowler;
        ball.runsBat = bat;
        ball.extras = extra;
        ball.extraType = type;
        ball.legal = legal;
        ball.wicketType = wicket;
        ball.playerOut = wicket == null ? null : state.striker;
        ball.runsTotal = state.runs;
        ball.wicketsTotal = state.wickets;
        ball.legalBallsTotal = state.legalBalls;
        ball.target = state.target;
        ball.commentary = template(ball);
        ball.commentarySource = "template";

        long saveStarted = System.nanoTime();
        // The sequence is assigned while holding the state lock. Persist avoids a merge lookup.
        if (wicket != null && state.wickets < 10) state.striker = PlayerRotation.nextBatter(state.wickets);
        if (DeliveryRules.rotates(total, legal, state.legalBalls % 6)) {
            String previous = state.striker;
            state.striker = state.nonStriker;
            state.nonStriker = previous;
        }
        boolean ended = DeliveryRules.inningsEnded(state.wickets, state.legalBalls, state.runs, state.target);
        boolean overComplete = legal && state.legalBalls % 6 == 0;
        if (overComplete && !ended) state.bowler = PlayerRotation.nextBowler(state.bowler, state.legalBalls / 6 + 1);
        if (ended) {
            if (state.innings == 1) {
                state.target = state.runs + 1;
                state.innings = 2;
            } else {
                state.game++;
                state.innings = 1;
                state.target = null;
            }
            state.legalBalls = 0;
            state.runs = 0;
            state.wickets = 0;
            state.striker = "A. Rao";
            state.nonStriker = "V. Iyer";
            state.bowler = PlayerRotation.firstBowler();
        }
        ball.recordStateAfter(state);
        ballWriter.insert(ball);
        Map<String, Object> payload = hub.wire(ball);
        int windowGame = state.game;
        int windowInnings = state.innings;
        int windowOver = ended ? 1 : ball.overNo + 1;
        boolean windowChanged = ended || ball.ballInOver == 1;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                long saveMs = (System.nanoTime() - saveStarted) / 1_000_000;
                hub.publish(payload, saveMs);
                if (ball.wicketType!=null) {
                    try { worker.wicket(ball.matchId,ball.seq); }
                    catch (org.springframework.core.task.TaskRejectedException ignored) {
                        org.slf4j.LoggerFactory.getLogger(SimulatorService.class)
                                .warn("Wicket push queue full for {} seq={}",ball.matchId,ball.seq);
                    }
                }
                worker.process(ball.matchId, ball.seq, ball.game, ball.innings, ball.overNo,
                        overComplete || ended, ended, windowGame, windowInnings, windowOver, windowChanged);
            }
        });
    }

    private String template(BallEntity ball) {
        int outcome = ball.wicketType != null ? 6 : "wide".equals(ball.extraType) ? 7
                : "no-ball".equals(ball.extraType) ? 8
                : switch (ball.runsBat) { case 1 -> 1; case 2 -> 2; case 3 -> 3; case 4 -> 4; case 6 -> 5; default -> 0; };
        return TEMPLATES[outcome][(int)(ball.seq % 3)];
    }

    @Transactional
    public Map<String, Object> simulate(String id, String action, Integer count) {
        MatchState state = states.locked(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Match not found"));
        if ("pause".equals(action)) state.running = false;
        else if ("resume".equals(action)) state.running = true;
        else if ("reset".equals(action)) {
            state.game++;
            state.innings = 1;
            state.legalBalls = 0;
            state.runs = 0;
            state.wickets = 0;
            state.target = null;
            state.striker = "A. Rao";
            state.nonStriker = "V. Iyer";
            state.bowler = PlayerRotation.firstBowler();
            state.running = true;
        } else if (action == null || "step".equals(action)) {
            int n = count == null ? 1 : count;
            if (n < 1 || n > 1000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "count must be 1..1000");
            for (int i = 0; i < n && state.running; i++) deliver(state);
        } else throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown action");
        return Map.of("lastSeq", state.lastSeq, "running", state.running);
    }
}

