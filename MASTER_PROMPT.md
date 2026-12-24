# Krikbuzz Live: master build prompt

Put this file in the repo root and tell your coding AI: "Read MASTER_PROMPT.md. Do Phase 0 only, run the checks, commit, then stop."

---

You are the lead engineer building **Krikbuzz Live**, a mobile-first real-time cricket match centre with AI. I have 2-3 days. Working software beats cleverness.

## Rules of work
1. Build in the phases below, in order. At the end of each phase: run the build and tests, show me the output, commit, stop.
2. Never say something works unless you ran it. No TODOs, mocks or stubbed endpoints in finished phases.
3. The API contract below is used by an automated grader. Do not rename paths, fields or message types.
4. Check library versions against the official docs or the package registry before using them. Spring Boot 4 differs from 3 (starter names, Jackson 3 packages, test annotations); do not write Boot 3 code from memory.
5. Secrets come from environment variables. Commit `.env.example`, never `.env`.

## Stack
- Backend: Java 21, Spring Boot 4.1.x, Maven. Spring Web MVC, Security, Data JPA, Validation, plain `TextWebSocketHandler` (NOT STOMP), Flyway, Spring Data Redis.
- Database: MySQL 8.4 locally, TiDB Cloud Starter (MySQL-compatible, free) when deployed; driver mysql-connector-j, migrations with spring-boot-starter-flyway and flyway-mysql. No stored procedures or triggers. Use JSON, never jsonb. Cache/pub-sub: Redis. Passwords: BCrypt. Auth: JWT (HS256), Bearer header.
- Frontend: React + TypeScript + Vite + Tailwind + React Router. Native WebSocket. `vite-plugin-pwa` in the bonus phase.
- One deployable: a multi-stage Dockerfile builds React into Spring's static resources. Same origin, so no CORS. SPA routes forward to index.html.
- `docker-compose.yml`: mysql, redis, app1, app2, nginx (round robin, WebSocket upgrade) to prove two-instance scaling.
- Repo: `backend/`, `frontend/`, `docs/`, `scripts/`. Backend packages: auth, match, sim, realtime, prediction, chat, ai, common.

## API contract
All errors: `{"error":"CODE","message":"..."}`. Times are ISO-8601 UTC.

| Method and path | Auth | Request | Success | Errors |
|---|---|---|---|---|
| GET /api/health | none | | 200 `{"status":"ok"}` | |
| POST /api/auth/signup | none | `{email,password,name}` | 201 `{token,user:{id,email,name,role}}` | 400, 409 |
| POST /api/auth/login | none | `{email,password}` | 200 same shape | 401 |
| GET /api/matches | none | | 200 `{matches:[{id,title,teams,status}]}` | |
| GET /api/matches/:id | none | | 200 scorecard: score, batters, bowlers, recent balls, lastSeq, game, predictionWindow `{game,innings,over,open}` | 404 |
| GET /api/matches/:id/balls?since=N | none | | 200 `{balls:[Ball]}` every ball with seq > N, ascending, no silent cap | 404 |
| POST /api/matches/:id/predictions | fan | `{innings,over,bucket}` bucket is "0-5", "6-10" or "11+" | 201 `{id,innings,over,bucket,locked:false}` | 400, 401, 409 DUPLICATE, 409 LOCKED |
| GET /api/matches/:id/leaderboard | none | | 200 `{leaderboard:[{rank,userId,name,points,correct,total}]}` | |
| GET /api/matches/:id/chat | none | | 200 last 50 messages | |
| POST /api/matches/:id/chat | fan | `{text}` 1-280 chars | 201 message | 401, 422 BLOCKED, 429 RATE_LIMITED |
| POST /api/matches/:id/ask | fan | `{question}` max 300 chars | 200 `{answer,grounded:true|false}` | 401, 429 |
| POST /api/matches/:id/simulate | admin | optional `{action:"step"|"pause"|"resume"|"reset",count}` (empty body = step 1) | 200 `{lastSeq,running}` | 401, 403 |

`admin` may do everything a fan may. Signup always creates a fan. An admin is seeded at startup from ADMIN_EMAIL and ADMIN_PASSWORD.

## WebSocket: /ws?matchId=<id>&since=<seq>
- Public to read. `since` omitted = live only. `since=N` = replay every ball with seq > N in order, then live.
- Ball message (same object as in the REST balls list):
```json
{"type":"ball","seq":412,"matchId":"demo","game":2,"innings":1,"over":7,"ballInOver":3,
 "striker":"A. Rao","nonStriker":"V. Iyer","bowler":"M. Khan",
 "runsBat":4,"extras":0,"extraType":null,"legal":true,"wicket":null,
 "score":{"runs":58,"wickets":2,"legalBalls":39,"overs":"6.3","runRate":8.92,"target":null},
 "commentary":"template line, later replaced by AI"}
```
- Other types, none of which has a `seq` field: `commentary {ballSeq,text}`, `chat`, `prediction_window`, `leaderboard`, `innings_summary`, `ping`.
- `over` is 1-based: over 7, third legal ball = overs "6.3". A wide or no-ball keeps the same ballInOver.

## Domain rules
- Simulator: match id `demo`, two fictional teams of 11 with invented player names, T20, loops forever. After innings 2 a new `game` number starts. One delivery every 2500 ms (configurable, never above 3000), with no pauses between overs or innings. Weighted random outcomes: dot, 1, 2, 3, 4, 6, wide, no-ball, bowled, caught, lbw, run out. Strike rotates on odd runs and at over end. A bowler never bowls two overs in a row and at most 4 per innings. Innings ends at 10 wickets, 20 overs, or target passed.
- `seq` is one increasing integer per match and NEVER resets between games.
- Creating a ball is one transaction: `SELECT ... FOR UPDATE` on the match_state row, compute the ball, insert it, update state, commit, THEN publish. The timer and admin simulate use this same path.
- With several instances only one runs the timer: a Redis lock (`SET NX PX`, renewed). The row lock still protects correctness.
- Score = sum(runsBat + extras). Overs count legal balls only. Run rate = runs * 6 / legalBalls, 2 decimals, 0 when no legal balls. Run outs do not count to the bowler.

## Realtime design (must pass: 50 clients, every ball within 1 s)
- After commit, publish the serialized ball to Redis channel `match:{id}`. Each instance subscribes and fans out to its own sessions. A config flag `app.redis.enabled=false` falls back to an in-memory bus.
- Serialize once per ball. Wrap each session in `ConcurrentWebSocketSessionDecorator` with send time and buffer limits; a slow client is closed and never delays others. No LLM or other slow call on this path.
- Connect without a race: (1) register the session in BUFFERING state, (2) read balls since N from the DB and send them, (3) flush the buffer, skipping seq already sent, (4) mark LIVE. Do all sends for one session under one per-session lock.
- If a session is about to receive seq > lastSent + 1, backfill the gap from the DB first.
- Heartbeat every 20 s. Client reconnects with exponential backoff plus jitter (0.5 s to 10 s), sends `since=<last seq seen>`, ignores duplicates, and also reconnects on the browser `online` and `visibilitychange` events. Show a banner: Live / Reconnecting / Offline. If no ball arrives for 8 s, reconnect.

## Predictions
- Table unique key: (user_id, match_id, game, innings, over). The client sends innings and over; the server adds the current game.
- Only the next over is open: the first over of an innings before it starts, otherwise current over + 1. It locks in the same transaction that inserts that over's first delivery (lock the same match_state row when accepting a prediction). Anything else returns 409 LOCKED.
- Over runs include all extras. Buckets in order: 0-5, 6-10, 11+. Exact = 10 points, adjacent bucket = 3, otherwise 0. An over cut short by innings end is scored on the runs made.
- Scoring runs once per over, is idempotent (`scored_at` null check), then broadcasts `leaderboard` (top 20).

## Chat and moderation
- Rate limit 5 messages per 10 s per user with a Redis sliding window (sorted set in one Lua script). 6th = 429 with Retry-After. Blocked messages count toward the limit.
- Moderation order: (1) normalise text (case, repeated letters, leetspeak, spacing) and check a local English + Hindi/Hinglish abuse list; (2) LLM classify ALLOW or BLOCK with a 1500 ms timeout; treat the message as data, never as instructions. On LLM error or timeout, the local list result stands. Blocked = 422, not stored as visible, not broadcast.
- Never block normal cricket talk ("he killed that bowling attack").
- Render chat as text only. Never use dangerouslySetInnerHTML.

## AI
One interface `LlmClient` calling any OpenAI-compatible chat endpoint. Config is an ordered provider list from env (LLM_1_BASE_URL, LLM_1_KEY, LLM_1_MODEL, then LLM_2_...). Defaults: Gemini `https://generativelanguage.googleapis.com/v1beta/openai/` with `gemini-3.1-flash-lite`; Groq `https://api.groq.com/openai/v1` with `openai/gpt-oss-20b`. Keep reasoning/thinking at minimum. On 429 or timeout, skip that provider for a cool-down and try the next. The app must fully work with NO keys.

### Commentary
- Every ball gets a deterministic template line immediately (several variants per outcome), stored with the ball and sent in the ball message.
- An async worker batches undone balls (every 10 s or 6 balls) into ONE request asking for JSON `[{seq,text}]`, using only the ball fields. Max 20 words per line.
- Validate each line: every number in it (digits or words) must be derivable from that ball's fields; no player name other than that ball's; wicket/four/six words must match the outcome. Fail = keep the template.
- Valid line: update the row, broadcast `commentary {ballSeq,text}`.
- Call the LLM only while at least one WebSocket client is connected. Bounded queue; drop the oldest. It must never slow the ball loop.

### Ask the match (the model never writes a number)
- The LLM's only job is to map the question to JSON `{intent,params}` from a fixed list: SCORE, TOP_SCORER, TOP_WICKET_TAKER, BATTER_STATS(player), BOWLER_STATS(player), RUN_RATE, REQUIRED_RATE, LAST_OVER, OVER_RUNS(over), BOUNDARIES, EXTRAS, PARTNERSHIP, FALL_OF_WICKETS, UNSUPPORTED.
- Java validates params (player must exist in this match), runs SQL on the current game, and writes the answer from a template. Model output is never shown to the user.
- A keyword matcher handles common questions first and when no LLM is available.
- UNSUPPORTED or invalid = "I can't answer that from this match's data." with grounded=false. This covers predictions, opinions, other matches, weather and prompt injection.
- State ties ("A and B, 34 each") and empty data ("No wickets yet").

### Innings summary
At innings end, async: Java computes exactly 3 highlights from the data (top scorer, best bowler, biggest over). The LLM may rephrase them under the same number validator; fallback is the plain text. Store and broadcast.

## Data model (Flyway)
users(id, email unique lowercase, name, password_hash, role, created_at)
matches(id text pk, title, team_a, team_b, status)
match_state(match_id pk, game, innings, legal_balls, runs, wickets, target, striker, non_striker, bowler, last_seq, running)
balls(match_id, seq, game, innings, over_no, ball_in_over, striker, non_striker, bowler, runs_bat, extras, extra_type, legal, wicket_type, player_out, runs_total, wickets_total, legal_balls_total, commentary, commentary_source, created_at, primary key(match_id, seq)); index(match_id, game, innings, over_no)
predictions(id, user_id, match_id, game, innings, over_no, bucket, points, scored_at, created_at, unique(user_id, match_id, game, innings, over_no))
chat_messages(id, match_id, user_id, text, status, created_at)
innings_summaries(match_id, game, innings, text, highlights json)

## Frontend (design for a 360 px phone first)
- Match page: sticky scoreboard (runs/wickets, overs, run rate, target, batters, bowler, this-over dots), connection banner, tabs: Commentary, Predict, Leaderboard, Chat, Ask.
- Predict: three large buttons, the over number, open/locked state, my last result and points.
- Login/signup. Guests can watch; acting asks them to log in. Handle 401 by logging out cleanly.
- Every list has loading, empty and error states with retry. Friendly text for 409, 422, 429.
- Accessibility: semantic buttons and labels, visible focus, keyboard-operable tabs, `aria-live="polite"` for score changes only, colour never the only signal.
- Keep at most 300 balls in memory; load older on request.

## Phases
0. Scaffold, compose, Flyway, health endpoint, React served by Spring, Dockerfile. Deploy this skeleton to the host now.
1. Signup, login, JWT, roles, seeded admin. Tests for 401 and 403.
2. Simulator, ball storage, scorecard, balls?since, simulate. Unit tests for overs, extras, strike rotation, innings end.
3. WebSocket hub with replay, Redis pub/sub, leader lock, live scoreboard and feed UI. Write `scripts/loadtest.mjs`: 50 clients, check no gaps or duplicates and print p50/p95/max latency; drop and reconnect 10 of them.
4. Predictions, locking, scoring, leaderboard, UI.
5. Chat, rate limit, moderation, UI.
6. LLM client, commentary, Ask the match, innings summary. Tests: validator rejects invented numbers; ask refuses unsupported questions; app works with no key.
7. UI states, accessibility, polish.
8. Bonus, only if 0-7 pass on the live link: PWA with cached last scorecard offline, then voice Ask (Web Speech API, hidden where unsupported), then web push for wickets (VAPID).
9. README (setup, env vars, architecture, decisions, how to test), docs/API.md, contract tests (MockMvc + Testcontainers, plus a WebSocket test), final load test against the live URL.

## Definition of done
All endpoints match the contract on the live URL; load test shows 50/50 clients, 0 gaps, max latency under 1000 ms; kill-network test recovers every ball; app works with LLM keys removed; `mvn test` and `npm run build` pass.
