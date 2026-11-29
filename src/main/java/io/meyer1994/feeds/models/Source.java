package io.meyer1994.feeds.models;

/** Chat platform a message came from. */
public enum Source {
  TWITCH("Twitch"),
  KICK("Kick");

  private final String label;

  Source(String label) {
    this.label = label;
  }

  /** Human-readable name shown in the UI. */
  public String label() {
    return label;
  }
}
