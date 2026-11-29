# Feeds

A Spring Boot WebFlux app that streams live Twitch and Kick chat for a channel
to the browser over Server-Sent Events.

## Run

```sh
mvn spring-boot:run
# or
docker compose up --build
```

Open `http://localhost:8080/s/xqc`. No credentials are needed: Twitch chat is
read anonymously, and Kick chat comes from Kick's public Pusher WebSocket.

## How it works

- `Twitch` and `Kick` each own a `ConcurrentHashMap<channel, Sinks.Many<ChatMessage>>`.
  `subscribe(channel)` uses `computeIfAbsent` to return the channel's sink as
  a flux. The first subscriber joins the Twitch channel or subscribes to the
  Kick chatroom. When the last subscriber leaves, the entry is removed and the
  app leaves or unsubscribes.
- Messages are `ChatMessageTwitch` / `ChatMessageKick`, which implement the
  sealed `models.ChatMessage`, with `models.Source` as the platform enum.
- `Routes` merges both fluxes for `/s/{channel}/events`, renders each message
  with the `chat-message` Thymeleaf fragment and sends it as an SSE event. The
  page uses a plain `EventSource` to append it.
