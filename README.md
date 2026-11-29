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
  event is named after its column (`twitch-xqc`), and a small `EventSource`
  script routes it to the right list. When the columns change, the page
  reconnects, and each channel's last-100 replay refills its list.

## Tracing

Traces are exported over OTLP to Jaeger (`docker compose up -d jaeger`), UI at
http://localhost:16686. Override the endpoint with `OTLP_TRACING_ENDPOINT`
(default `http://localhost:4318/v1/traces`).
