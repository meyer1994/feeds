package io.meyer1994.feeds;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pusher.client.Pusher;
import io.meyer1994.feeds.models.ChatMessage;
import io.meyer1994.feeds.models.ChatMessageKick;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

/**
 * Kick chat: subscribes to a channel's chatroom on its first subscriber and unsubscribes after the
 * last.
 */
@Service
public class Kick {
  private static final Logger LOG = LoggerFactory.getLogger(Kick.class);

  /** Messages replayed to each new subscriber of a channel. */
  private static final int HISTORY = 100;

  private static final String CHAT_MESSAGE_EVENT = "App\\Events\\ChatMessageEvent";

  private final Pusher pusher;
  private final ChatStore store;
  private final HttpClient http = HttpClient.newHttpClient();
  private final ObjectMapper mapper = new ObjectMapper();
  private final Map<String, Sinks.Many<ChatMessage>> channels = new ConcurrentHashMap<>();
  private final Map<String, CompletableFuture<String>> pusherChannels = new ConcurrentHashMap<>();

  public Kick(Pusher pusher, ChatStore store) {
    this.pusher = pusher;
    this.store = store;
  }

  public Flux<ChatMessage> subscribe(String channel) {
    String key = channel.trim().toLowerCase(Locale.ROOT);
    Sinks.Many<ChatMessage> sink = channels.computeIfAbsent(key, this::join);
    return sink.asFlux().doFinally(signal -> leaveIfUnused(key, sink));
  }

  private Sinks.Many<ChatMessage> join(String channel) {
    Sinks.Many<ChatMessage> sink = Sinks.many().replay().limit(HISTORY);
    CompletableFuture<String> subscription =
        resolveChatroomId(channel)
            .thenApply(
                name -> {
                  LOG.info("Subscribing to Kick channel {} ({})", channel, name);
                  pusher
                      .subscribe(name)
                      .bind(CHAT_MESSAGE_EVENT, e -> onMessage(channel, e.getData(), sink));
                  return name;
                });
    subscription.exceptionally(
        error -> {
          LOG.warn("Could not subscribe to Kick channel {}: {}", channel, error.toString());
          return null;
        });
    pusherChannels.put(channel, subscription);
    return sink;
  }

  private void leaveIfUnused(String channel, Sinks.Many<ChatMessage> sink) {
    channels.computeIfPresent(
        channel,
        (key, current) -> {
          if (current != sink || current.currentSubscriberCount() > 0) {
            return current;
          }
          // Runs once the lookup finishes, so a still-pending subscribe is undone as
          // well.
          pusherChannels
              .remove(channel)
              .thenAccept(
                  name -> {
                    LOG.info("Unsubscribing from Kick channel {} ({})", channel, name);
                    pusher.unsubscribe(name);
                  });
          return null;
        });
  }

  private void onMessage(String channel, String data, Sinks.Many<ChatMessage> sink) {
    try {
      Message message = mapper.readValue(data, Message.class);
      sink.tryEmitNext(
          store.save(
              new ChatMessageKick(
                  channel,
                  message.chatroomId(),
                  "kick:" + message.id(),
                  message.sender().id(),
                  message.sender().username(),
                  message.content(),
                  timestamp(message.createdAt()))));
    } catch (IOException | RuntimeException e) {
      LOG.warn("Could not parse Kick message for {}: {}", channel, e.toString());
    }
  }

  private CompletableFuture<String> resolveChatroomId(String channel) {
    HttpRequest request =
        HttpRequest.newBuilder(
                URI.create(String.format("https://kick.com/api/v2/channels/%s/chatroom", channel)))
            .timeout(Duration.ofSeconds(10))
            .header("Accept", "application/json")
            .header("User-Agent", "xh/0.25.3")
            .GET()
            .build();

    return http.sendAsync(request, HttpResponse.BodyHandlers.ofString())
        .thenApply(
            response -> {
              if (response.statusCode() != 200) {
                var status = response.statusCode();
                var msg = String.format("Kick chatroom lookup returned HTTP %d", status);
                throw new IllegalStateException(msg);
              }

              try {
                String body = response.body();
                long id = mapper.readTree(body).get("id").asLong();
                return String.format("chatrooms.%d.v2", id);
              } catch (IOException e) {
                throw new IllegalStateException(e);
              }
            });
  }

  private static Instant timestamp(String createdAt) {
    try {
      return Instant.parse(createdAt);
    } catch (RuntimeException e) {
      return Instant.now();
    }
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  record Message(
      String id,
      @JsonProperty("chatroom_id") long chatroomId,
      String content,
      @JsonProperty("created_at") String createdAt,
      Sender sender) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record Sender(long id, String username) {}
}
