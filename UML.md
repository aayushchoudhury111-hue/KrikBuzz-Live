# Krikbuzz Live: UML diagrams

## 1. Use cases
```mermaid
flowchart LR
  Guest([Guest])
  Fan([Fan])
  Admin([Admin])
  subgraph Krikbuzz Live
    U1((View live score))
    U2((Receive deliveries))
    U3((Read commentary))
    U4((Recover missed balls))
    U5((Sign up / log in))
    U6((Predict next over))
    U7((View leaderboard))
    U8((Chat))
    U9((Ask the match))
    U10((Control simulator))
  end
  Guest --- U1 & U2 & U3 & U4 & U5 & U7
  Fan --- U6 & U8 & U9
  Admin --- U10
  Fan -. is a .-> Guest
  Admin -. is a .-> Fan
```

## 2. Components and deployment
```mermaid
flowchart TB
  subgraph Phone
    UI[React app]
  end
  subgraph App["Spring Boot app, 1..n instances"]
    API[REST controllers]
    SEC[JWT security filter]
    HUB[WebSocket hub]
    SIM[Ball simulator]
    PRED[Prediction service]
    CHAT[Chat service]
    AI[AI service]
  end
  PG[(PostgreSQL)]
  RD[(Redis)]
  LLM[[Gemini / Groq]]
  UI -->|HTTPS| SEC --> API
  UI <-->|WebSocket| HUB
  API --> PRED & CHAT & AI
  SIM --> PG
  SIM -->|publish ball| RD
  RD -->|subscribe| HUB
  HUB -->|replay| PG
  PRED --> PG
  CHAT --> PG
  CHAT -->|rate limit, publish| RD
  AI --> PG
  AI --> LLM
  CHAT --> AI
```

## 3. Class diagram
```mermaid
classDiagram
  class User { +Long id; +String email; +String name; +Role role }
  class Match { +String id; +String title; +String status }
  class MatchState { +int game; +int innings; +int legalBalls; +int runs; +int wickets; +long lastSeq }
  class Ball { +long seq; +int over; +int runsBat; +int extras; +boolean legal; +Wicket wicket; +String commentary }
  class Prediction { +int game; +int innings; +int over; +Bucket bucket; +Integer points }
  class ChatMessage { +String text; +Status status }
  class SimulatorService { +tick(); +step(count); +pause() }
  class BallService { +createNext(matchId) Ball }
  class MatchHub { +connect(session, since); +broadcast(event) }
  class PredictionService { +submit(user, req); +scoreOver(matchId) }
  class ChatService { +post(user, text) ChatMessage }
  class ModerationService { +check(text) Verdict }
  class CommentaryWorker { +enqueue(ball); +flush() }
  class AskService { +answer(matchId, question) Answer }
  class LlmClient { <<interface>> +complete(prompt) String }
  class ProviderChain
  LlmClient <|.. ProviderChain
  Match "1" --> "1" MatchState
  Match "1" --> "*" Ball
  User "1" --> "*" Prediction
  User "1" --> "*" ChatMessage
  Match "1" --> "*" Prediction
  SimulatorService --> BallService
  BallService --> MatchState
  BallService --> Ball
  BallService ..> MatchHub : event
  BallService ..> PredictionService : over ended
  BallService ..> CommentaryWorker : enqueue
  ChatService --> ModerationService
  ModerationService --> LlmClient
  CommentaryWorker --> LlmClient
  AskService --> LlmClient
```

## 4. Entity relationships
```mermaid
erDiagram
  USERS ||--o{ PREDICTIONS : makes
  USERS ||--o{ CHAT_MESSAGES : writes
  MATCHES ||--|| MATCH_STATE : has
  MATCHES ||--o{ BALLS : contains
  MATCHES ||--o{ PREDICTIONS : receives
  MATCHES ||--o{ CHAT_MESSAGES : hosts
  MATCHES ||--o{ INNINGS_SUMMARIES : has
  USERS { bigint id PK
    string email UK
    string password_hash
    string role }
  BALLS { string match_id PK
    bigint seq PK
    int game
    int innings
    int over_no
    int runs_bat
    int extras
    string commentary }
  PREDICTIONS { bigint id PK
    bigint user_id FK
    int game
    int innings
    int over_no
    string bucket
    int points }
```

## 5. Sequence: live ball and reconnect
```mermaid
sequenceDiagram
  participant S as Simulator
  participant D as PostgreSQL
  participant R as Redis
  participant H as Hub
  participant F as Fan
  S->>D: lock state, insert ball seq 101, commit
  S->>R: publish seq 101
  R->>H: seq 101
  H->>F: ball 101
  Note over F: network lost
  S->>D: balls 102 to 108
  F->>H: connect since=101
  H->>H: register as BUFFERING
  H->>D: select seq > 101
  D-->>H: 102..108
  H->>F: 102..108 in order
  R->>H: seq 109 (buffered)
  H->>F: 109, then LIVE
```

## 6. Sequence: prediction
```mermaid
sequenceDiagram
  participant F as Fan
  participant A as API
  participant D as PostgreSQL
  participant S as Simulator
  F->>A: POST prediction, over 8
  A->>D: lock match_state, check over 8 not started
  alt open and first prediction
    A-->>F: 201
  else started or duplicate
    A-->>F: 409
  end
  S->>D: first ball of over 8 (window closes)
  S->>D: last ball of over 8
  S->>D: score predictions once (10 / 3 / 0)
  S-->>F: leaderboard update over WebSocket
```

## 7. Sequence: ask the match
```mermaid
sequenceDiagram
  participant F as Fan
  participant A as AskService
  participant L as LLM
  participant D as PostgreSQL
  F->>A: who is the top scorer?
  A->>L: map question to an intent
  L-->>A: TOP_SCORER
  alt supported
    A->>D: SQL over stored balls
    D-->>A: rows
    A-->>F: answer written by a Java template
  else unsupported
    A-->>F: refusal
  end
```

## 8. Sequence: chat moderation
```mermaid
sequenceDiagram
  participant F as Fan
  participant C as ChatService
  participant R as Redis
  participant M as Moderation
  participant H as Hub
  F->>C: POST chat
  C->>R: sliding window check
  alt more than 5 in 10 s
    C-->>F: 429
  else allowed
    C->>M: word list, then LLM (1.5 s limit)
    alt abusive
      C-->>F: 422
    else clean
      C->>H: broadcast
      C-->>F: 201
    end
  end
```

## 9. State: prediction window for one over
```mermaid
stateDiagram-v2
  [*] --> Open : previous over starts
  Open --> Locked : first delivery of this over
  Locked --> Scored : over or innings ends
  Scored --> [*]
```
