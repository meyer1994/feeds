package io.meyer1994.feeds;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pusher.client.Pusher;
import io.meyer1994.feeds.models.ChatMessageKick;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.FluxSink;

/**
 * Streams Kick chat per channel, subscribing to the chatroom on first subscriber and unsubscribing
 * after the last.
 */
@Service
public class Kick {
  private static final Logger LOG = LoggerFactory.getLogger(Kick.class);
  private static final String CHAT_MESSAGE_EVENT = "App\\Events\\ChatMessageEvent";

  private final Pusher pusher;
  private final HttpClient http = HttpClient.newHttpClient();
  private final ObjectMapper mapper = new ObjectMapper();
  private final SharedChannels<ChatMessageKick> channels = new SharedChannels<>(this::connect);

  public Kick(Pusher pusher) {
    this.pusher = pusher;
  }

  public Flux<ChatMessageKick> stream(String channel) {
    return channels.get(channel.trim().toLowerCase());
  }

  private Flux<ChatMessageKick> connect(String channel) {
    return Flux.create(
        sink -> {
          AtomicBoolean disposed = new AtomicBoolean();
          CompletableFuture<String> pusherChannel =
              resolveChatroomId(channel)
                  .thenApply(
                      id -> {
                        synchronized (disposed) {
                          if (disposed.get()) {
                            return null;
                          }

                          LOG.info("Subscribing to Kick channel {} ({})", channel, id);

                          pusher
                              .subscribe(id)
                              .bind(CHAT_MESSAGE_EVENT, e -> onMessage(channel, e.getData(), sink));
                          return id;
                        }
                      })
                  .exceptionally(
                      error -> {
                        LOG.warn(
                            "Could not resolve chatroom ID for Kick channel {}: {}",
                            channel,
                            error.toString());
                        sink.error(error);
                        return null;
                      });

          sink.onDispose(
              () -> {
                synchronized (disposed) {
                  disposed.set(true);
                  String name = pusherChannel.getNow(null);
                  if (name != null) {
                    LOG.info("Unsubscribing from Kick channel {} ({})", channel, name);
                    pusher.unsubscribe(name);
                  }
                }
              });
        },
        FluxSink.OverflowStrategy.LATEST);
  }

  private void onMessage(String channel, String data, FluxSink<ChatMessageKick> sink) {
    try {
      Message message = mapper.readValue(data, Message.class);
      sink.next(
          new ChatMessageKick(
              channel,
              message.chatroomId(),
              message.id(),
              message.sender().id(),
              message.sender().username(),
              message.content(),
              timestamp(message.createdAt())));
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
                var msg =
                    String.format("Kick chatroom lookup returned HTTP %d", response.statusCode());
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
