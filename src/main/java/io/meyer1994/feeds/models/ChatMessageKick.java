package io.meyer1994.feeds.models;

import java.time.Instant;

/** A Kick chat message. {@code id} is prefixed with the platform, e.g. {@code kick:abc123}. */
public record ChatMessageKick(
    String channel,
    long chatroomId,
    String id,
    long userId,
    String username,
    String text,
    Instant timestamp)
    implements ChatMessage {
  @Override
  public Source source() {
    return Source.KICK;
  }
}
