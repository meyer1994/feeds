package io.meyer1994.feeds;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.twitch4j.chat.ITwitchChat;
import com.github.twitch4j.chat.events.channel.ChannelMessageEvent;
import io.meyer1994.feeds.models.Channel;
import io.meyer1994.feeds.models.ChatMessage;
import io.meyer1994.feeds.models.ChatMessageTwitch;
import io.meyer1994.feeds.models.Source;
import io.meyer1994.feeds.models.StreamInfo;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

/** Twitch chat: joins a channel on its first subscriber and leaves after the last. */
@Service
public class Twitch {
  private static final Logger LOG = LoggerFactory.getLogger(Twitch.class);

  /** Messages replayed to each new subscriber of a channel. */
  private static final int HISTORY = 100;

  /** The public client id twitch.tv's own web player sends. */
  private static final String WEB_CLIENT_ID = "kimne78kx3ncx6brgo4mv6wki5h1ko";

  private final HttpClient http = HttpClient.newHttpClient();
  private final ObjectMapper mapper = new ObjectMapper();
  private final ITwitchChat chat;
  private final ChatStore store;
  private final Map<String, Sinks.Many<ChatMessage>> channels = new ConcurrentHashMap<>();

  public Twitch(ITwitchChat chat, ChatStore store) {
    this.chat = chat;
    this.store = store;
    chat.getEventManager().onEvent(ChannelMessageEvent.class, this::onMessage);
  }

  public Flux<ChatMessage> subscribe(String channel) {
    String key = channel.trim().toLowerCase(Locale.ROOT);
    Sinks.Many<ChatMessage> sink = channels.computeIfAbsent(key, this::join);
    return sink.asFlux().doFinally(signal -> leaveIfUnused(key, sink));
  }

  private Sinks.Many<ChatMessage> join(String channel) {
    LOG.info("Joining Twitch channel {}", channel);
    chat.joinChannel(channel);
    return Sinks.many().replay().limit(HISTORY);
  }

  private void leaveIfUnused(String channel, Sinks.Many<ChatMessage> sink) {
    channels.computeIfPresent(
        channel,
        (key, current) -> {
          if (current != sink || current.currentSubscriberCount() > 0) {
            return current;
          }
          LOG.info("Leaving Twitch channel {}", channel);
          chat.leaveChannel(channel);
          return null;
        });
  }

  private void onMessage(ChannelMessageEvent event) {
    String channel = event.getChannel().getName().toLowerCase(Locale.ROOT);
    Sinks.Many<ChatMessage> sink = channels.get(channel);
    if (sink == null) {
      return;
    }
    sink.tryEmitNext(
        store.save(
            ChatMessageTwitch.builder()
                .channel(channel)
                .id(event.getMessageEvent().getMessageId().map(id -> "twitch:" + id).orElse(null))
                .userId(event.getUser().getId())
                .username(event.getUser().getName())
                .text(event.getMessage())
                .timestamp(event.getFiredAtInstant())
                .color(
                    event
                        .getMessageEvent()
                        .getUserChatColor()
                        .filter(c -> !c.isBlank())
                        .orElse(null))
                .badges(List.copyOf(event.getMessageEvent().getBadges().keySet()))
                .parts(
                    Emotes.twitch(
                        event.getMessage(),
                        event.getMessageEvent().getTagValue("emotes").orElse(null)))
                .build()));
  }

  /**
   * Stream info from Twitch's public web GraphQL API, the one twitch.tv itself uses. It needs no
   * account, but it is undocumented and may change.
   */
  public Mono<StreamInfo> info(String channel) {
    Channel key = new Channel(Source.TWITCH, channel);
    String query =
        "query($login:String!){user(login:$login){followers{totalCount}"
            + " stream{viewersCount title createdAt game{name}}}}";
    ObjectNode body = mapper.createObjectNode().put("query", query);
    body.putObject("variables").put("login", channel);
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("https://gql.twitch.tv/gql"))
            .timeout(Duration.ofSeconds(10))
            .header("Client-Id", WEB_CLIENT_ID)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build();
    return Mono.fromFuture(() -> http.sendAsync(request, HttpResponse.BodyHandlers.ofString()))
        .map(
            response -> {
              if (response.statusCode() != 200) {
                throw new IllegalStateException(
                    "Twitch GQL returned HTTP " + response.statusCode());
              }
              JsonNode user = read(response.body()).path("data").path("user");
              JsonNode followers = user.path("followers").path("totalCount");
              Long followerCount = followers.isNumber() ? followers.asLong() : null;
              JsonNode stream = user.path("stream");
              if (!stream.isObject()) {
                return StreamInfo.offline(key, followerCount);
              }
              return StreamInfo.builder()
                  .channel(key)
                  .live(true)
                  .viewers(stream.path("viewersCount").asLong())
                  .title(stream.path("title").asText(null))
                  .category(stream.path("game").path("name").asText(null))
                  .startedAt(Instant.parse(stream.path("createdAt").asText()))
                  .followers(followerCount)
                  .build();
            });
  }

  private JsonNode read(String json) {
    try {
      return mapper.readTree(json);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }
}
