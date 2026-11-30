package io.meyer1994.feeds.models;

import java.time.Instant;
import java.util.List;
import lombok.Builder;
import lombok.Value;

/** A Kick chat message. */
@Value
@Builder
public class ChatMessageKick implements ChatMessage {
  String channel;
  long chatroomId;
  String id;
  long userId;
  String username;
  String text;
  Instant timestamp;
  String color;
  List<String> badges;

  @Override
  public Source getSource() {
    return Source.KICK;
  }
}
