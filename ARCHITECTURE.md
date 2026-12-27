# Krikbuzz Live architecture

## Deployment and data flow

```mermaid
flowchart LR
  Browser["React / Vite PWA"] -->|HTTPS REST| API["Spring MVC + Security"]
  Browser <-->|WebSocket /ws| Hub["WebSocket hub"]
  API --> Services["Match, prediction, chat and Ask services"]
  Services --> DB[("MySQL / TiDB")]
  Simulator["Scheduled simulator"] -->|transaction: state + ball| DB
  Simulator -->|after commit| Redis[("Redis / Upstash")]
  Redis -->|pub/sub| Hub
  Redis -->|leader lock, chat limits, LLM budgets| Services
  Hub -->|replay by seq| DB
  Services --> Worker["Background commentary and summary"]
  Simulator --> Worker
  Worker -->|validated updates| DB
  Worker -->|events| Redis
  Worker --> LLM["Gemini / Groq"]
  Services --> LLM
  Simulator --> Push["Optional Web Push"]
  Push -->|subscriptions and claims| DB
```

The root Dockerfile builds the React assets and packages them with the Spring
application. Render runs one container. TiDB Cloud supplies MySQL-compatible
storage and Upstash supplies Redis. The local Compose topology adds MySQL,
Redis, two application instances and nginx for a fan-out demonstration.

## Delivery and recovery

The simulator locks the match state row, writes a ball with the next sequence
number and updates the score in one transaction. It publishes after commit.
Redis distributes the event to each instance, which sends it through
per-session queues. A slow connection does not block other sockets.

On reconnect, the client sends its last sequence as `since`. The hub reads
later balls in ascending order and backfills detected gaps before sending
newer balls. Sequence numbers continue across games and resets. A reset
starts a new game and preserves deliveries.

## Data model

| Data | Key and purpose |
| --- | --- |
| Users | ID and unique email, name, BCrypt password hash and role |
| Matches | Match ID, teams, status and recorded venue and role metadata |
| Match state | Match ID, game, innings, legal balls, runs, wickets, target and current players |
| Balls | Match ID and sequence, game, innings, delivery outcome, score, timestamp and commentary source |
| Predictions | User, match, game, innings and over uniquely identify a prediction; points and scoring timestamp record settlement |
| Chat messages | ID, match, user, text, visibility and creation time |
| Innings summaries | Match, game and innings identify a summary with three highlights and a source |
| Push subscriptions and claims | Subscription endpoint hashes identify subscriptions; match and sequence identify wicket send claims |

Overs count legal deliveries. Runs include extras. Predictions are locked
under the same state-row lock used by the simulator and score 10, 3 or 0
points for exact, adjacent or other buckets. Figures and Ask answers come
from stored deliveries and match metadata.

## AI and failure handling

Every ball is saved with an immediate deterministic commentary line. A
background worker can replace recent lines with validated Gemini output
while clients are connected. Redis coordinates the interval, daily budgets
and cooldowns. Ask, moderation and summaries try Groq first and Gemini as
fallback. The model chooses an Ask intent; Java writes the answer from
recorded data. The local word list remains available if moderation fails.
Innings summaries fall back to computed facts when validation or providers
fail. No provider key is required for the core match centre.

## Trade-offs and limits

- The live feed prioritises persistence and low latency. AI work is
  asynchronous, and a limited budget means many balls retain template text.
- Redis and the database are shared dependencies. If Redis is unavailable,
  shared LLM budget reservations fail closed. Realtime cross-instance
  delivery and distributed limits depend on Redis availability.
- The simulator uses a database row lock for correctness. At high traffic,
  socket connections, Redis fan-out and database contention need capacity
  planning. The 50-client test does not establish 100,000-fan capacity.
- Push is opt-in and best effort. A shared claim prevents duplicate sends,
  but a crash after claiming can lose a notification.
- Match names and statistics are simulated. The app does not claim to
  represent a real fixture or supply unrecorded player information.
