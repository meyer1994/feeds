package io.meyer1994.feeds.models;

import java.time.Duration;
import java.time.Instant;
import lombok.Builder;
import lombok.Value;

/**
 * Public stream info for one channel, polled from the platform. Stream fields are null while
 * offline; {@code followers} is null when unknown.
 */
@Value
@Builder
public class StreamInfo {
  Channel channel;
  boolean live;
  Long viewers;
  String title;
  String category;
  Instant startedAt;
  Long followers;

  public static StreamInfo offline(Channel channel, Long followers) {
    return builder().channel(channel).live(false).followers(followers).build();
  }

  /** Time live, e.g. {@code 2h 05m}; null while offline. */
  public String getUptime() {
    if (startedAt == null) {
      return null;
    }
    Duration d = Duration.between(startedAt, Instant.now());
    return d.isNegative() ? "0h 00m" : String.format("%dh %02dm", d.toHours(), d.toMinutesPart());
  }
}
