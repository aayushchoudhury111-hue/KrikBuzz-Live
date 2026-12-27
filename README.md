# Krikbuzz Live

Krikbuzz is a Spring Boot and React cricket match centre. It serves the SPA and JSON API from one origin, streams deliveries over a native WebSocket, and uses Redis for cross-instance delivery and simulator leadership.

See [ARCHITECTURE.md](ARCHITECTURE.md) for the deployment diagram, data model
and trade-offs, and [docs/API.md](docs/API.md) for the API and WebSocket contract.

## Submission links

- Repository — https://github.com/aayushchoudhury111-hue/KrikBuzz-Live
- Live app — https://krikbuzz-live-ug93.onrender.com

## Feature status

| Feature | Status |
| --- | --- |
| Auth and roles | Signup, login, JWT and server-side fan/admin authorization |
| Live score and replay | Sequenced deliveries, scorecard, reconnect and Redis fan-out |
| Predictions | Next-over locking, duplicate protection, 10/3/0 scoring and leaderboard |
| Chat | Realtime messages, rate limiting, local and optional LLM moderation |
| AI | Validated commentary, grounded Ask and innings summaries with deterministic fallbacks |
| Mobile and offline | Responsive UI, keyboard controls and cached scorecard |
| Optional features | Voice Ask and opt-in wicket push; push requires VAPID configuration |

The hosted environment can retain older code until a new deployment completes.
AI output depends on provider availability and budget. A template or computed
summary is a valid fallback. The hosted push configuration must be enabled
before notifications can be tested.

## Test logins

For a local review, sign up a disposable fan using `reviewer@example.test`
and a local-only password of your choice, then log in with the same details.
The admin account is seeded from `ADMIN_EMAIL` and `ADMIN_PASSWORD` on
first startup. Set those privately in your local `.env` or deployment
environment. Do not publish production credentials. Hosted reviewers can
create their own fan account through signup.

## AI usage log

| Date | Use | Verification |
| --- | --- | --- |
| 2026-12-27 | Codex-assisted review, implementation and tests for commentary budgets and summary validation | Backend tests and frontend build passed locally |
| 2026-12-27 | Gemini/Groq integration paths reviewed; Gemini commentary and Groq-first foreground routing use stored facts | Provider tests used a fake HTTP provider; hosted sample contained template commentary and computed summaries |
| 2026-12-27 | Hosted WebSocket load test | 50 clients, 10 reconnects, 0 gaps or duplicates, live max 418 ms in that run |

The application logs provider outcomes without logging keys. These entries
describe observed checks and assistance. They do not establish that every
hosted ball was AI-written or that a provider has unlimited quota.

## Local setup

Prerequisites: Java 21, Node.js, Docker Compose, and a copy of this repository. Copy `.env.example` to `.env` and replace the local credentials before exposing the app beyond a development machine. Then run:

```sh
docker compose up --build
```

Open `http://localhost:8080`. Nginx routes HTTP and WebSocket requests to either Spring instance. MySQL is exposed locally on port 3307 and Redis on 6379. The app seeds the `demo` match and an admin account from the environment. The compose defaults are for local development only.

## Environment variables

| Variable | Purpose |
| --- | --- |
| `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD` | MySQL connection |
| `REDIS_URL` | Redis pub/sub, rate limiter and simulator leader lock |
| `JWT_SECRET` | HS256 signing secret; use at least 32 characters |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | Seeded admin account |
| `SIM_INTERVAL_MS` | Delivery interval, capped at 3000 ms |
| `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`, `VAPID_SUBJECT` | Optional Web Push keys and contact URI, such as a mailto URI |
| `LLM_1_BASE_URL`, `LLM_1_KEY`, `LLM_1_MODEL` | Gemini, used for commentary and as foreground fallback |
| `LLM_2_BASE_URL`, `LLM_2_KEY`, `LLM_2_MODEL` | Groq, used first for Ask, moderation and innings summaries |
| `LLM_COMMENTARY_INTERVAL_MS`, `LLM_COMMENTARY_BATCH_SIZE`, `LLM_COMMENTARY_DAILY_LIMIT` | Minimum interval, batch size and daily call cap. Defaults are 60000 ms, 48 balls and 60 calls |
| `LLM_1_DAILY_LIMIT`, `LLM_2_DAILY_LIMIT` | Maximum HTTP attempts per UTC day per provider, default 100 each |
| `LLM_1_FOREGROUND_RESERVE`, `LLM_2_FOREGROUND_RESERVE` | Capacity reserved for Ask and moderation, default 20 each |

LLM keys may be empty. Match simulation, template commentary, keyword-based Ask, chat, and predictions do not require a provider key. Never put a real key in `.env.example` or source control.

Commentary uses Gemini only, while a match client is connected, in batches of
up to 48 recent balls. The effective interval is at least one UTC day divided
by the smaller of the commentary cap and the provider limit minus its reserve.
At the defaults this is 24 minutes. Older unconverted balls retain their
instant templates. A shared daily counter also enforces the cap, including
failed HTTP attempts. Foreground usage can reduce the available background
budget further. Ask, moderation and
innings summaries try Groq first, then Gemini. A 429 honors `Retry-After`, or uses a
10-minute cooldown when it is absent or invalid. Commentary cooldowns are
separate from foreground cooldowns. Redis shares cooldowns, daily counters and the
commentary interval across instances. If Redis is unavailable, LLM requests
are skipped in shared mode. Set limits to match your provider plan. Innings
summaries validate model output against recorded names and figures and fall back
to deterministic highlights when unavailable or invalid.
An innings completion claims one stored summary per match, game and innings
before requesting an LLM response in the background. Each of the three highlights
is checked against its own computed fact. The Commentary view shows the stored
summary and its source, including for fans who join later. A provider failure
leaves the computed summary available without delaying ball delivery.

## Architecture

The backend uses Spring MVC, Spring Security/JWT, JPA, Flyway, MySQL and Redis. `SimulatorService` writes a ball and updates match state in one transaction; after commit it publishes the ball and schedules commentary work. Ball sequence numbers are monotonic per match across games and resets. Reset starts a new game and preserves the ball history. `LiveHub` replays missing rows from the database, then fans out Redis events to local WebSocket clients. Redis leader election keeps only one instance running the timer.

The React/Vite client consumes the scorecard, feed and WebSocket path. API paths, request/response fields, statuses and realtime message shapes are listed in [docs/API.md](docs/API.md).
The socket includes the post-delivery state. The client updates figures from
deliveries and fetches the detailed scorecard only when a scorecard view is open.

## Optional wicket notifications

Generate a VAPID P-256 key pair using a Web Push key-generation tool and set the
three VAPID variables in Render. Keep the private key secret and stable across
instances. With HTTPS and a supported browser, a signed-in fan can enable or
disable alerts from Home. Leave the variables empty to disable push. Each wicket
is claimed in the shared database before sending, so two instances cannot send
it twice. Sends are best effort. A crash after claiming can lose an alert.
Expired subscriptions are removed on HTTP 404 or 410 from the push service.

## Two-instance demo

`docker-compose.yml` defines `app1` and `app2` from the same image and environment anchor. `nginx.conf` puts both in a round-robin upstream and forwards WebSocket upgrade headers. Redis is shared by the instances for ball and UI-event pub/sub, chat limits and simulator leadership. Connect through Nginx at port 8080; direct app ports are intentionally not published. This describes the configured topology; run Compose locally to observe it.

## Tests and build commands

Run backend tests from `backend/` with `./mvnw test` (Windows: `mvnw.cmd test`). Run the frontend checks from `frontend/` with `npm ci` and `npm run build`. The backend tests include request-contract coverage and unit tests for prediction scoring and commentary validation. These commands are instructions; this documentation does not claim a run result.

## Decisions and operational notes

- API errors have the stable `{ "error": "CODE", "message": "..." }` shape. Authentication and authorization failures use the same shape.
- WebSocket ball events are the same ball object returned by the REST replay endpoint. Reconnect with the last seen `seq` as `since`; replay returns every later stored ball in order, and duplicate sequence numbers are ignored by the hub.
- Match data and player names are generated fictional data. Stats shown by the app are calculations over those simulated deliveries, not real-world statistics.
- The shared Redis fan-out and bounded per-session WebSocket sends are intended to support multiple app instances. No 100,000-fan load result is claimed; use the load test and deployment telemetry to establish capacity for a specific environment.
- LLM output is treated as untrusted. Commentary is validated against delivery fields; Ask uses the model only to select a supported intent and Java builds the answer. No-key behavior uses templates and keyword matching.

