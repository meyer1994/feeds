package io.meyer1994.feeds.models;

import java.time.Instant;

/** A chat message from any platform. The UI only depends on this type. */
public sealed interface ChatMessage permits ChatMessageTwitch, ChatMessageKick {
  Source source();

  String channel();

  String id();

  String username();

  String text();

  Instant timestamp();
}
