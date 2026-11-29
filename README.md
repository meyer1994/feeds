# Feeds

A Spring Boot WebFlux app that streams live Twitch and Kick chat for a channel
to the browser over Server-Sent Events.

## Run

```sh
mvn spring-boot:run
# or
docker compose up --build
```

Open `http://localhost:8080/`, then add columns, or go straight to a board
such as `http://localhost:8080/?twitch=xqc&kick=sxb` (up to 8 columns, in
query order). No credentials are needed: Twitch chat is
read anonymously, and Kick chat comes from Kick's public Pusher WebSocket.

## How it works

- `Twitch` and `Kick` each own a `ConcurrentHashMap<channel, Sinks.Many<ChatMessage>>`.
  `subscribe(channel)` uses `computeIfAbsent` to return the channel's sink as
  a flux. The first subscriber joins the Twitch channel or subscribes to the
  Kick chatroom. When the last subscriber leaves, the entry is removed and the
  app leaves or unsubscribes.
- Messages are `ChatMessageTwitch` / `ChatMessageKick`, which implement the
  sealed `models.ChatMessage`, with `models.Source` as the platform enum.
- `/` is a board: one column per channel, each with the platform's embedded
  player and that channel's chat. Columns are added and removed client-side,
  without reloading, and the URL (`?twitch=xqc&kick=sxb`) is kept in sync, so
  boards can be bookmarked.
- `/events` merges the subscriptions for every column into one SSE stream. Each
  event is named after its column (`twitch:xqc`), and a small `EventSource`
  script routes it to the right list. When the columns change, the page
  reconnects, and each channel's last-100 replay refills its list.

## Storage

`ChatStore` saves every message to the Postgres table `chat_message`
(`schema.sql`), once per message rather than once per viewer. `Twitch` and
`Kick` call `store.save(message)`, which inserts through R2DBC in the
background and returns the message, which is then emitted to viewers. If the
database is down, the error is logged and chat keeps streaming. Duplicates are
skipped with `ON CONFLICT (source, message_id) DO NOTHING`.

```sh
docker compose up -d postgres   # trust auth, localhost:5432
```

## Tracing

Tracing is zero-code: the Docker image runs the
[OpenTelemetry Java agent](https://opentelemetry.io/docs/zero-code/java/agent/),
which auto-instruments Netty/WebFlux, Reactor, R2DBC and HTTP clients and exports
to Jaeger (UI at http://localhost:16686). Configure it with `OTEL_*` env vars
(`otel.*` keys in `application.properties`, which the agent reads via `otel.javaagent.configuration-file`; `OTEL_*` env vars override them). Maven copies the agent to `target/opentelemetry-javaagent.jar`, and
`mvn spring-boot:run` starts with it attached (exporting to `localhost:4318`).

Per-flow spans come from config, not code:
(`otel.instrumentation.methods.include` in `application.properties`) wraps `Twitch`/`Kick` `subscribe` and
`onMessage` and `ChatStore.insert` in spans; for methods returning `Mono`/`Flux`
the span lasts until the flow completes. Each chat message is one trace:
`*.onMessage > ChatStore.insert > INSERT`.
