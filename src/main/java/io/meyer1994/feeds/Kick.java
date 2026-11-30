package io.meyer1994.feeds;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pusher.client.Pusher;
import io.meyer1994.feeds.models.Channel;
import io.meyer1994.feeds.models.ChatMessage;
import io.meyer1994.feeds.models.ChatMessageKick;
import io.meyer1994.feeds.models.Source;
import io.meyer1994.feeds.models.StreamInfo;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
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
      Sender sender = message.getSender();
      Identity identity = sender.getIdentity();
      sink.tryEmitNext(
          store.save(
              ChatMessageKick.builder()
                  .channel(channel)
                  .chatroomId(message.getChatroomId())
                  .id("kick:" + message.getId())
                  .userId(sender.getId())
                  .username(sender.getUsername())
                  .text(message.getContent())
                  .parts(Emotes.kick(message.getContent()))
                  .timestamp(timestamp(message.getCreatedAt()))
                  .color(identity == null ? null : identity.getColor())
                  .badges(
                      identity == null || identity.getBadges() == null
                          ? List.of()
                          : identity.getBadges().stream().map(Badge::getType).toList())
                  .build()));
    } catch (IOException | RuntimeException e) {
      LOG.warn("Could not parse Kick message for {}: {}", channel, e.toString());
    }
  }

  private CompletableFuture<String> resolveChatroomId(String channel) {
    return getJson(String.format("https://kick.com/api/v2/channels/%s/chatroom", channel))
        .thenApply(json -> String.format("chatrooms.%d.v2", json.get("id").asLong()));
  }

  private static Instant timestamp(String createdAt) {
    try {
      return Instant.parse(createdAt);
    } catch (RuntimeException e) {
      return Instant.now();
    }
  }

  @Value
  @Builder
  @Jacksonized
  @JsonIgnoreProperties(ignoreUnknown = true)
  static class Message {
    String id;

    @JsonProperty("chatroom_id")
    long chatroomId;

    String content;

    @JsonProperty("created_at")
    String createdAt;

    Sender sender;
  }

  @Value
  @Builder
  @Jacksonized
  @JsonIgnoreProperties(ignoreUnknown = true)
  static class Sender {
    long id;
    String username;
    Identity identity;
  }

  @Value
  @Builder
  @Jacksonized
  @JsonIgnoreProperties(ignoreUnknown = true)
  static class Identity {
    String color;
    @Builder.Default List<Badge> badges = List.of();
  }

  @Value
  @Builder
  @Jacksonized
  @JsonIgnoreProperties(ignoreUnknown = true)
  static class Badge {
    String type;
  }

  /** Stream info from the same public channel endpoint used for the chatroom lookup. */
  public Mono<StreamInfo> info(String channel) {
    Channel key = new Channel(Source.KICK, channel);
    return Mono.fromFuture(() -> getJson("https://kick.com/api/v2/channels/" + channel))
        .map(
            json -> {
              JsonNode followers = json.path("followers_count");
              Long followerCount = followers.isMissingNode() ? null : followers.asLong();
              JsonNode stream = json.path("livestream");
              if (!stream.isObject() || !stream.path("is_live").asBoolean(true)) {
                return StreamInfo.offline(key, followerCount);
              }
              JsonNode categories = stream.path("categories");
              return StreamInfo.builder()
                  .channel(key)
                  .live(true)
                  .viewers(stream.path("viewer_count").asLong())
                  .title(stream.path("session_title").asText(null))
                  .category(
                      categories.isArray() && !categories.isEmpty()
                          ? categories.get(0).path("name").asText(null)
                          : null)
                  .startedAt(kickTime(stream.path("start_time").asText(null)))
                  .followers(followerCount)
                  .build();
            });
  }

  /** Kick sends {@code 2026-11-29 17:03:00} in UTC. */
  private static Instant kickTime(String value) {
    if (value == null) {
      return null;
    }
    try {
      return LocalDateTime.parse(value.replace(' ', 'T')).toInstant(ZoneOffset.UTC);
    } catch (RuntimeException e) {
      return null;
    }
  }

  private CompletableFuture<JsonNode> getJson(String url) {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(10))
            .header("Accept", "application/json")
            .header("User-Agent", "xh/0.25.3")
            .GET()
            .build();
    return http.sendAsync(request, HttpResponse.BodyHandlers.ofString())
        .thenApply(
            response -> {
              if (response.statusCode() != 200) {
                throw new IllegalStateException(
                    String.format("Kick %s returned HTTP %d", url, response.statusCode()));
              }
              try {
                return mapper.readTree(response.body());
              } catch (IOException e) {
                throw new IllegalStateException(e);
              }
            });
  }
}
