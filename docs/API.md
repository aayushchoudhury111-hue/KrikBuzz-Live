# API contract

All times are ISO-8601 UTC. All errors use `{ "error": "CODE", "message": "..." }`. Auth uses `Authorization: Bearer <token>`. Signup creates a fan; an admin is seeded through `ADMIN_EMAIL` and `ADMIN_PASSWORD`. Admins can use fan endpoints.

## HTTP endpoints

| Method and path | Auth | Request | Success | Error statuses | Audit |
| --- | --- | --- | --- | --- | --- |
| `GET /api/health` | Public | — | 200 `{status:"ok"}` | — | OK — `common/SecurityConfig.java`, `match/MatchController.java` |
| `POST /api/auth/signup` | Public | `{email,password,name}` | 201 `{token,user:{id,email,name,role}}` | 400 invalid; 409 email exists | OK — `auth/AuthController.java`, `auth/AuthService.java` |
| `POST /api/auth/login` | Public | `{email,password}` | 200 signup shape | 400 invalid; 401 credentials | OK — `auth/AuthController.java`, `auth/AuthService.java` |
| `GET /api/matches` | Public | — | 200 `{matches:[{id,title,teams,status}]}` | — | OK — `match/MatchController.java` |
| `GET /api/matches/{id}` | Public | — | 200 scorecard with `score`, `batters`, `bowlers`, `battingFigures:[{name,runs,balls,fours,sixes}]`, `bowlingFigures:[{name,overs,legalBalls,runs,wickets}]`, `recentBalls`, `lastSeq`, `game`, `predictionWindow:{game,innings,over,open}` | 404 | OK — `match/MatchController.java`, `match/InningsFigures.java`; figures are computed from stored balls for the current game and innings |
| `GET /api/matches/{id}/balls?since=N` | Public | `since` defaults to 0 | 200 `{balls:[Ball]}`, every row with `seq > N`, ascending, no cap | 400 malformed `since`; 404 | OK — `match/MatchController.java` |
| `POST /api/matches/{id}/predictions` | Fan/admin | `{innings,over,bucket}`; bucket `0-5`, `6-10`, or `11+` | 201 `{id,innings,over,bucket,locked:false}` | 400 invalid; 401; 409 `DUPLICATE` or `LOCKED` | MISMATCH found and fixed: body validation now enforces positive innings/over and allowed bucket — `match/FanController.java`, `match/PredictionService.java` |
| `GET /api/matches/{id}/leaderboard` | Public | — | 200 `{leaderboard:[{rank,userId,name,points,correct,total}]}` | 404 for unknown match | OK — `match/FanController.java`, `match/PredictionService.java` |
| `GET /api/matches/{id}/chat` | Public | — | 200 `{messages:[last 50 visible messages]}` | 404 for unknown match | OK — `match/FanController.java`, `match/ChatService.java` |
| `POST /api/matches/{id}/chat` | Fan/admin | `{text}` 1–280 chars | 201 message | 400 invalid; 401; 422 `BLOCKED`; 429 `RATE_LIMITED` with `Retry-After` | MISMATCH found and fixed: request validation now enforces nonblank text and max 280 — `match/FanController.java`; service enforces full range/status — `match/ChatService.java` |
| `POST /api/matches/{id}/ask` | Fan/admin | `{question}` 1–300 chars | 200 `{answer,grounded}` | 400 invalid; 401; 404; 429 | MISMATCH found and fixed: request validation now enforces nonblank text and max 300 — `ai/AskController.java`; unsupported questions return the documented false answer — `ai/AskService.java` |
| `POST /api/matches/{id}/simulate` | Admin | Optional `{action:"step"|"pause"|"resume"|"reset",count}`; empty body steps once | 200 `{lastSeq,running}` | 400 invalid action/count; 401; 403 | OK — `common/SecurityConfig.java`, `match/MatchController.java`, `sim/SimulatorService.java` |

Validation and malformed JSON errors use HTTP 400 and the common error shape. Security failures are explicitly serialized as JSON by `SecurityConfig`. Rate limit errors include `Retry-After: 10`.

## Ball JSON

REST replay and WebSocket ball events use the same fields. Nullable values remain JSON `null`. `createdAt` is the stored ball timestamp as an ISO-8601 UTC string, including on replay and events relayed through Redis.

```json
{
  "type": "ball", "seq": 412, "matchId": "demo", "game": 2,
  "innings": 1, "over": 7, "ballInOver": 3,
  "striker": "A. Rao", "nonStriker": "V. Iyer", "bowler": "M. Khan",
  "runsBat": 4, "extras": 0, "extraType": null, "legal": true,
  "wicket": null,
  "score": {"runs":58,"wickets":2,"legalBalls":39,"overs":"6.3","runRate":8.92,"target":null},
  "commentary": "template line, later replaced by AI", "createdAt": "2026-01-02T03:04:05Z"
}
```

## WebSocket `/ws?matchId=<id>&since=<seq>`

The socket is public to read. Without `since`, it starts live at the newest sequence. With `since=N`, it replays every stored ball whose sequence is greater than N, in ascending order, then transitions to live delivery. On a gap, the server backfills from persisted balls. Reconnect clients with their last received sequence; clients should ignore duplicates. `seq` never resets across games or reset actions.

| Type | Fields | Sequence field |
| --- | --- | --- |
| `ball` | Exact Ball JSON above | `seq` (monotonic per match) |
| `commentary` | `{type:"commentary",ballSeq,text,source:"ai"}` | No `seq` |
| `chat` | `{type:"chat",message}` | No `seq` |
| `prediction_window` | `{type,game,innings,over,open}` | No `seq` |
| `leaderboard` | `{type,leaderboard}` | No `seq` |
| `innings_summary` | `{type,game,innings,text,highlights,summary,source}` | No `seq` |
| `ping` | `{type:"ping"}` | No `seq` |

The ball timestamp is included by `match/MatchController.java` and `realtime/LiveHub.java`. `prediction_window` is emitted after delivery commit from `sim/SimulatorService.java`.

Ball JSON also includes `commentarySource`, either `template` or `ai`.
New deliveries also include `playerOut` and `stateAfter:{game,innings,striker,nonStriker,bowler,score}`.
The score in `stateAfter` describes the next live state, including an innings
or game transition. Older stored deliveries may omit `stateAfter`.
Template text is available immediately. Validated AI replacements arrive
as separate commentary events and are persisted for replay.

## GET /api/matches/{id}/scorecard

Returns the current game as `{game,lastSeq,innings,balls,summaries,liveHighlights}`. Unknown matches return 404.
The `balls` array uses the ball JSON above, ordered by sequence. Each innings contains
`number,runs,wickets,legalBalls,extras,batting,bowling,fall,partnerships,overs`.
Batting rows contain `name,runs,balls,fours,sixes,dismissal,bowler`. Bowling rows
contain `name,overs,maidens,runs,wickets,economy`. Fall rows contain
`wicket,runs,player,kind,bowler,ball`. Partnership rows contain
`first,second,runs,balls,endedWithWicket`. Over rows contain
`number,runs,wickets,legalBalls,endScore,endWickets,complete`.
Figures are calculated from stored deliveries. Extras are grouped by recorded type.
Unrecorded dismissal details remain null. The data does not establish a playing XI
or yet-to-bat list.

`summaries` contains stored summaries for the current and preceding game, ordered
by descending game and ascending innings. Each entry contains
`{game,innings,summary,highlights,source}`. `highlights` contains 3 strings for a
completed innings. `source` is `ai`, `computed`, or `mixed`. The WebSocket event
also retains `text` as an alias of `summary`. The server computes the facts from
stored deliveries, validates each model highlight against its own facts, and
uses computed text when validation or the provider fails. The summary must match
the validated highlights in order. Existing summaries are marked `computed`.
`liveHighlights` is null when no innings is in progress. Otherwise it has the
same shape as a summary and contains 3 computed highlights from current deliveries.
Completed innings without a stored summary also receive a computed fallback in
`summaries` while background generation is pending or unavailable.

## Optional Web Push

| Method and path | Auth | Request | Response |
| --- | --- | --- | --- |
| `GET /api/push/config` | Public | — | `{enabled,publicKey?}` |
| `POST /api/push/subscribe` | Fan/admin | `{endpoint,keys:{p256dh,auth}}` | `{subscribed:true}` |
| `POST /api/push/unsubscribe` | Fan/admin | `{endpoint}` | `{subscribed:false}` |

Push is disabled until VAPID keys and a subject are configured. Subscription
endpoints must use HTTPS and a supported browser push service. A shared database
claim prevents duplicate wicket sends across instances. Delivery is best effort.

