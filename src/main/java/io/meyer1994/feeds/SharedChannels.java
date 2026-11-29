package io.meyer1994.feeds;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import reactor.core.publisher.Flux;

/**
 * Keeps one shared upstream flux per channel. The upstream is subscribed when the first subscriber
 * arrives and cancelled (disposing the platform subscription) when the last one leaves; a later
 * subscriber connects it again.
 */
final class SharedChannels<T> {
  private final Map<String, Flux<T>> fluxes = new ConcurrentHashMap<>();
  private final Function<String, Flux<T>> upstream;

  SharedChannels(Function<String, Flux<T>> upstream) {
    this.upstream = upstream;
  }

  Flux<T> get(String channel) {
    return fluxes.computeIfAbsent(channel, c -> upstream.apply(c).publish().refCount());
  }
}
