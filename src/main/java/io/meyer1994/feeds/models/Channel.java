package io.meyer1994.feeds.models;

import java.util.Locale;

/** A channel on one platform, e.g. Twitch "xqc". */
public record Channel(Source source, String name) {
  /** Stable id used for the page column and its SSE event name, e.g. {@code twitch-xqc}. */
  public String id() {
    return source.name().toLowerCase(Locale.ROOT) + "-" + name;
  }
}
