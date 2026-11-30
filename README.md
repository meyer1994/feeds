# Feeds

A Spring Boot WebFlux app that streams live Twitch and Kick chat for a channel
to the browser over Server-Sent Events.

## Run

```sh
mvn spring-boot:run
# or
docker compose up --build
```

Open `http://localhost:8080/` and pick a layout, or go straight to one, such as
`http://localhost:8080/merged?twitch=xqc&kick=sxb` (up to 8 channels, in
query order). No credentials are needed: Twitch chat is
read anonymously, and Kick chat comes from Kick's public Pusher WebSocket.

## How it works

- `Twitch` and `Kick` each own a `ConcurrentHashMap<channel, Sinks.Many<ChatMessage>>`.
  `subscribe(channel)` uses `computeIfAbsent` to return the channel's sink as
  a flux. The first subscriber joins the Twitch channel or subscribes to the
  Kick chatroom. When the last subscriber leaves, the entry is removed and the
  app leaves or unsubscribes.
- Messages are `ChatMessageTwitch` / `ChatMessageKick` (Lombok `@Value` +
  `@Builder`), which implement the sealed `models.ChatMessage`, with
  `models.Source` as the platform enum. Each carries the user's name color and
  chat badges (broadcaster, moderator, vip, subscriber, ...), and its text split
  into text and native emote parts (`Emotes`: Kick's `[emote:id:name]` markers,
  Twitch's `emotes` tag), rendered as images.
- Stream info (live, viewers, uptime, category, title, followers) is polled every
  60 s per channel, with no account: Kick's public `api/v2/channels/{slug}`, and
  Twitch's public web GraphQL API (the one twitch.tv uses; undocumented, so it
  may change). It is sent on the same SSE stream as `info:<channel id>`.
- `/` is a landing page with two layouts, which take the same query
  (`?twitch=xqc&kick=sxb`):
  - `/sidebyside`: one column per channel, its embedded player, then its own chat.
  - Both scroll sideways with snapping; on phones each column/player is full
    width, so a swipe moves exactly one.
  - `/merged`: players in a row on top, every chat merged into one list below,
    each message tagged with its channel.
- Both pages use one Alpine.js component (`static/board.js`). Channels are added
  and removed client-side, without reloading, and the URL is kept in sync, so
  boards can be bookmarked and switched between layouts.
- `/events` merges the subscriptions for every channel into one SSE stream. Each
  event is named after its channel (`twitch:xqc`), and the component routes it
  to that channel's list, or to the shared one on `/merged`. When the columns change, the page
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
(`otel.instrumentation.methods.include` in `application.properties`) wraps every method of `App`, `Routes`,
`Twitch`, `Kick` and `ChatStore` in spans (data records are left out); for methods returning `Mono`/`Flux`
the span lasts until the flow completes. Each chat message is one trace:
`*.onMessage > ChatStore.save > ChatStore.insert > INSERT`.
