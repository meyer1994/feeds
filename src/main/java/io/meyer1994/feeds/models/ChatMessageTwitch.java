package io.meyer1994.feeds.models;

import java.time.Instant;
import java.util.List;
import lombok.Builder;
import lombok.Value;

/** A Twitch chat message. */
@Value
@Builder
public class ChatMessageTwitch implements ChatMessage {
  String channel;
  String id;
  String userId;
  String username;
  String text;
  Instant timestamp;
  String color;
  List<String> badges;
  List<Part> parts;

  @Override
  public Source getSource() {
    return Source.TWITCH;
  }
}
