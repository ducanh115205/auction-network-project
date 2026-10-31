# System Architecture

> Graded under **A3 — Architecture & Concurrency Design**. Explain **what** you built and **why**.
> The diagrams below are a reference design — replace them with your own.

---

## 1. Concurrency Model

How the server serves many clients at once is the central decision of this project.

```mermaid
graph TD
    subgraph Iterative - not acceptable
        IT_ACC["accept()"] --> IT_PRO["serve client to completion"] --> IT_ACC
    end
    subgraph Thread-per-client
        TP_ACC["accept()"] -->|spawn| T1["thread: client A"]
        TP_ACC -->|spawn| T2["thread: client B"]
    end
    subgraph Thread pool
        PL_ACC["accept()"] --> Q["task queue"] --> W1["worker 1"]
        Q --> W2["worker K"]
    end
    subgraph Event loop / async I/O
        EV["one loop: select / poll / epoll / async runtime"] --> H["non-blocking handlers"]
    end
```

| Model | How it works | Strengths | Weaknesses | Typical tools |
|-------|-------------|-----------|------------|---------------|
| **Thread-per-client** | New thread per accepted connection; blocking I/O | Simple to write and reason about | Memory per thread; limited by OS thread count | Java `Thread`, Python `threading`, C `pthread_create` |
| **Thread pool** | Fixed K workers take tasks from a queue | Bounded resources | Clients wait when all workers are busy (with blocking I/O, K workers ≈ K clients) | Java `ExecutorService`, Python `concurrent.futures` |
| **Event loop / async I/O** | Few threads multiplex many non-blocking sockets | Scales to many connections with little memory | Harder to write; blocking calls stall everyone | Java NIO `Selector`, Python `asyncio`, Node.js, Go goroutines (runtime-managed) |

**Our model:** *(which one, and why it fits your expected load and your team)*

---

## 2. Components

```mermaid
classDiagram
    class ServerApplication { +start() +stop() }
    class ConnectionListener { +acceptLoop() }
    class ClientHandler { +run() +send(msg) +close() }
    class SessionManager { -activeSessions +register() +unregister() +broadcast() +sendTo() }
    class ProtocolCodec { +decode(bytes) Message +encode(Message) bytes }
    ServerApplication --> ConnectionListener
    ConnectionListener --> ClientHandler : creates
    ClientHandler --> ProtocolCodec : uses
    ClientHandler --> SessionManager : uses
```

| Component | Responsibility | Owner (member) |
|-----------|----------------|----------------|
| ConnectionListener | Accept connections, enforce connection limits | |
| ClientHandler | Read/write one connection, reassemble frames, dispatch commands | |
| SessionManager | Track online clients and rooms; must be thread-safe | |
| ProtocolCodec | Bytes ↔ messages (framing, serialization, validation) | |
| Client | User interface, send commands, display server pushes | |

---

## 3. Shared State & Thread Safety

List **every** piece of state accessed by more than one thread/task, and how it is protected.

| Shared state | Accessed by | Protection | Notes |
|--------------|-------------|-----------|-------|
| *(e.g., online users map)* | all handlers | *(e.g., `ConcurrentHashMap`, mutex)* | |
| *(e.g., room membership)* | | | |

Guidelines:

- Protect every read-modify-write on shared data (`synchronized`, mutex, lock, or a concurrent collection).
- If code ever holds two locks, always acquire them in the same global order (prevents deadlock).
- Do not hold a lock while doing network I/O to a client — a slow client would block everyone.
- Prefer atomics for simple flags and counters.

---

## 4. Connection Lifecycle

```mermaid
stateDiagram-v2
    [*] --> Connected : TCP accepted
    Connected --> Authenticated : AUTH ok
    Connected --> Closed : auth failed / timeout
    Authenticated --> Authenticated : commands
    Authenticated --> Closing : QUIT / ping timeout / read error
    Closing --> Closed : unregister session, close socket
    Closed --> [*]
```

How does the server detect each way a connection can end (clean `QUIT`, EOF, reset, silence) and what does it clean up?

---

## 5. Deployment

| Container | Image / language | Port | Configuration |
|-----------|------------------|------|---------------|
| `server` | | 5000 | `SERVER_HOST`, `SERVER_PORT` |
| `client` | | — | `CLIENT_TARGET_HOST`, `CLIENT_TARGET_PORT` |

---

## 6. Authentication and HTTP API Security

The Spring HTTP API uses stateless JWT authentication based on Spring Security's OAuth2 Resource Server support.
Registration hashes passwords with BCrypt before persistence. Login delegates credential checking to
`AuthenticationManager`; `JwtProvider` then returns an HS256-signed JWT containing `sub` (username), `userId`,
`roles`, `iss`, `iat`, and `exp`. The resource server validates the signature, issuer, and expiration for protected
HTTP requests, while `JwtAuthenticationConverter` maps the `roles` claim to Spring Security authorities.

- `/public/**` and `/error` do not require a token; other HTTP paths require `Authorization: Bearer <token>`.
- `/admin/**` requires `ROLE_ADMIN`; `/user/**` accepts `ROLE_USER` or `ROLE_ADMIN`; any remaining HTTP path
  requires a valid token and can be restricted further with method-level annotations.
- The signing secret comes only from `JWT_SIGNER_KEY` and must contain at least 32 UTF-8 bytes.
- JWTs are signed, not encrypted; HTTPS is still required when the HTTP API is deployed outside a trusted network.
- This filter chain protects Spring HTTP endpoints. The manual TCP server must validate authentication separately
  when auction commands are added to the custom application protocol.

## 7. Design Decisions

| Decision | Alternatives considered | Why we chose this |
|----------|------------------------|-------------------|
| Stateless JWT for the Spring HTTP API | Server-side HTTP sessions | Works with multiple server instances without shared session storage; token expiry limits lifetime |
| BCrypt password hashing | Plain text, reversible encryption | Passwords cannot be recovered from the database; BCrypt includes salt and configurable work factor |
| HS256 signing key from environment | Hard-coded key, asymmetric signing | Simple for one server while keeping credentials outside Git; asymmetric keys can be adopted if multiple independent issuers/verifiers are needed |
