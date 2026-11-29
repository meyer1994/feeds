package io.meyer1994.feeds;

import com.github.twitch4j.chat.ITwitchChat;
import com.github.twitch4j.chat.events.channel.ChannelMessageEvent;
import io.meyer1994.feeds.models.ChatMessageTwitch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.FluxSink;

/** Streams Twitch chat per channel, joining on first subscriber and leaving after the last. */
@Service
public class Twitch {
  private static final Logger LOG = LoggerFactory.getLogger(Twitch.class);

  private final ITwitchChat chat;
  private final SharedChannels<ChatMessageTwitch> channels = new SharedChannels<>(this::connect);

  public Twitch(ITwitchChat chat) {
    this.chat = chat;
  }

  public Flux<ChatMessageTwitch> stream(String channel) {
    return channels.get(channel.trim().toLowerCase());
  }

  private Flux<ChatMessageTwitch> connect(String channel) {
    return Flux.create(
        sink -> {
          LOG.info("Joining Twitch channel {}", channel);
          var subscription =
              chat.getEventManager()
                  .onEvent(ChannelMessageEvent.class, event -> onMessage(channel, event, sink));
          chat.joinChannel(channel);
          sink.onDispose(
              () -> {
                LOG.info("Leaving Twitch channel {}", channel);
                subscription.dispose();
                chat.leaveChannel(channel);
              });
        },
        FluxSink.OverflowStrategy.LATEST);
  }

  private static void onMessage(
      String channel, ChannelMessageEvent event, FluxSink<ChatMessageTwitch> sink) {
    if (!channel.equalsIgnoreCase(event.getChannel().getName())) {
      return;
    }
    sink.next(
        new ChatMessageTwitch(
            channel,
            event.getMessageEvent().getMessageId().orElse(null),
            event.getUser().getId(),
            event.getUser().getName(),
            event.getMessage(),
            event.getFiredAtInstant()));
  }
}
