# Feeds

A Spring Boot WebFlux app that streams live Twitch and Kick chat for a channel
to the browser over Server-Sent Events.

## Run

```sh
mvn spring-boot:run
# or
docker compose up --build
```

Open `http://localhost:8080/c/xqc`. No credentials are needed: Twitch chat is
read anonymously, and Kick chat comes from Kick's public Pusher WebSocket.

## How it works

- `Twitch` and `Kick` each expose `stream(channel)`, which returns a shared
  `Flux<ChatMessage>` (`publish().refCount()` via `SharedChannels`).
- The first subscriber joins the Twitch channel or subscribes to the Kick
  chatroom. Later subscribers share that upstream. When the last one
  disconnects, the app leaves the channel or unsubscribes.
- `Twitch` emits `ChatMessageTwitch`, and `Kick` emits `ChatMessageKick`. Both
  implement the sealed `models.ChatMessage` interface, with `models.Source` as
  the platform enum.
- `Routes` merges both into a single `Flux<ChatMessage>` and passes it to the
  `/c/{channel}` page as a Thymeleaf `ReactiveDataDriverContextVariable`.
  Thymeleaf streams the page and flushes each message to the browser as it
  arrives, with no JavaScript. CSS shows the newest message first and only the
  last 100.
