package io.meyer1994.feeds.models;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Chat platform a message came from. */
@Getter
@RequiredArgsConstructor
public enum Source {
  TWITCH("Twitch"),
  KICK("Kick");

  /** Human-readable name shown in the UI. */
  private final String label;
}
