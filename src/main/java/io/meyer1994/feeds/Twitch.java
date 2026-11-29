package io.meyer1994.feeds;

import com.github.twitch4j.chat.ITwitchChat;
import com.github.twitch4j.chat.events.channel.ChannelMessageEvent;
import io.meyer1994.feeds.models.ChatMessage;
import io.meyer1994.feeds.models.ChatMessageTwitch;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

/** Twitch chat: joins a channel on its first subscriber and leaves after the last. */
@Service
public class Twitch {
  private static final Logger LOG = LoggerFactory.getLogger(Twitch.class);

  /** Messages replayed to each new subscriber of a channel. */
  private static final int HISTORY = 100;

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
            new ChatMessageTwitch(
                channel,
                event.getMessageEvent().getMessageId().map(id -> "twitch:" + id).orElse(null),
                event.getUser().getId(),
                event.getUser().getName(),
                event.getMessage(),
                event.getFiredAtInstant())));
  }
}
