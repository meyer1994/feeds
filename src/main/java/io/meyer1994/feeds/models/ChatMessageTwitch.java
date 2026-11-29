package io.meyer1994.feeds.models;

import java.time.Instant;

/** A Twitch chat message. {@code id} is prefixed with the platform, e.g. {@code twitch:abc123}. */
public record ChatMessageTwitch(
    String channel, String id, String userId, String username, String text, Instant timestamp)
    implements ChatMessage {
  @Override
  public Source source() {
    return Source.TWITCH;
  }
}
