package io.meyer1994.feeds.models;

import java.time.Instant;
import java.util.List;

/** A chat message from any platform. The UI only depends on this type. */
public sealed interface ChatMessage permits ChatMessageTwitch, ChatMessageKick {
  Source getSource();

  String getChannel();

  /** Prefixed with the platform, e.g. {@code twitch:abc123}; null when the platform sent none. */
  String getId();

  String getUsername();

  String getText();

  Instant getTimestamp();

  /** Name color as {@code #rrggbb}, or null when the user has none. */
  String getColor();

  /** The text split into plain text and emote image parts, for display. */
  List<Part> getParts();

  /** Badge names, e.g. {@code broadcaster}, {@code moderator}, {@code subscriber}. */
  List<String> getBadges();
}
