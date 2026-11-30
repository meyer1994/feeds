package io.meyer1994.feeds.models;

import java.util.Locale;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Value;

/** A channel on one platform, e.g. Twitch "xqc". */
@Value
@Builder
@AllArgsConstructor
public class Channel {
  Source source;
  String name;

  /** Stable id used for the page column and its SSE event names, e.g. {@code twitch:xqc}. */
  public String getId() {
    return source.name().toLowerCase(Locale.ROOT) + ":" + name;
  }
}
