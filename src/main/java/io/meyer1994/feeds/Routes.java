package io.meyer1994.feeds;

import io.meyer1994.feeds.models.Channel;
import io.meyer1994.feeds.models.ChatMessage;
import io.meyer1994.feeds.models.ChatMessageKick;
import io.meyer1994.feeds.models.ChatMessageTwitch;
import io.meyer1994.feeds.models.Source;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import reactor.core.publisher.Flux;

@Controller
public class Routes {
  private static final int MAX_CHANNELS = 8;
  private static final Pattern CHANNEL = Pattern.compile("[a-z0-9_-]{1,50}");
  private static final DateTimeFormatter TIME =
      DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

  private final Twitch twitch;
  private final Kick kick;
  private final TemplateEngine templates;
  private final Set<String> twitchSuggestions;
  private final Set<String> kickSuggestions;

  public Routes(
      Twitch twitch,
      Kick kick,
      TemplateEngine templates,
      @Value("${app.twitch.channels:}") Set<String> twitchChannels,
      @Value("${app.kick.channels:}") Set<String> kickChannels) {
    this.twitch = twitch;
    this.kick = kick;
    this.templates = templates;
    this.twitchSuggestions = new TreeSet<>(twitchChannels);
    this.kickSuggestions = new TreeSet<>(kickChannels);
  }

  /** Landing page: pick a layout; any {@code ?twitch=..&kick=..} channels are passed along. */
  @GetMapping(path = "/", produces = MediaType.TEXT_HTML_VALUE)
  public String index() {
    return "index";
  }

  /** One column per channel: its player, then its own chat. */
  @GetMapping(path = "/sidebyside", produces = MediaType.TEXT_HTML_VALUE)
  public String sidebyside(Model model) {
    return board(model, "sidebyside");
  }

  /** Players in a grid on top, every channel's chat merged into one list below. */
  @GetMapping(path = "/merged", produces = MediaType.TEXT_HTML_VALUE)
  public String merged(Model model) {
    return board(model, "merged");
  }

  /**
   * Both layouts are built client-side from the query string (e.g. {@code ?twitch=xqc&kick=sxb})
   * and stream their chat from {@link #events}.
   */
  private String board(Model model, String view) {
    model.addAttribute("max", MAX_CHANNELS);
    model.addAttribute("twitchSuggestions", twitchSuggestions);
    model.addAttribute("kickSuggestions", kickSuggestions);
    return view;
  }

  /**
   * One SSE stream for every column on the board (browsers cap connections per host). Each event is
   * named after its channel's {@link Channel#id()} so the page can route it to the right column.
   */
  @ResponseBody
  @GetMapping(path = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public Flux<ServerSentEvent<String>> events(
      @RequestParam(name = "twitch", defaultValue = "") List<String> twitchChannels,
      @RequestParam(name = "kick", defaultValue = "") List<String> kickChannels) {
    Set<Channel> channels = new LinkedHashSet<>();
    twitchChannels.forEach(name -> channels.add(new Channel(Source.TWITCH, normalize(name))));
    kickChannels.forEach(name -> channels.add(new Channel(Source.KICK, normalize(name))));
    if (channels.size() > MAX_CHANNELS) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "At most " + MAX_CHANNELS + " channels");
    }

    List<Flux<ServerSentEvent<String>>> streams =
        channels.stream()
            .map(channel -> subscribe(channel).map(message -> toEvent(channel, message)))
            .toList();
    return Flux.merge(streams);
  }

  private Flux<ChatMessage> subscribe(Channel channel) {
    return switch (channel.source()) {
      case TWITCH -> twitch.subscribe(channel.name());
      case KICK -> kick.subscribe(channel.name());
    };
  }

  private ServerSentEvent<String> toEvent(Channel channel, ChatMessage message) {
    Context context = new Context(Locale.ROOT);
    context.setVariable("m", message);
    context.setVariable("time", TIME.format(message.timestamp()));
    context.setVariable("channelId", channel.id());
    context.setVariable("userId", userId(message));
    context.setVariable("username", prefix(message) + message.username());
    String html = templates.process("layout", Set.of("chat-message"), context).strip();
    return ServerSentEvent.builder(html).event(channel.id()).id(message.id()).build();
  }

  /** Prefixed user id, e.g. {@code twitch:12826} or {@code kick:4781}; null if unknown. */
  private static String userId(ChatMessage message) {
    String id =
        switch (message) {
          case ChatMessageTwitch m -> m.userId();
          case ChatMessageKick m -> String.valueOf(m.userId());
        };
    return id == null ? null : prefix(message) + id;
  }

  /** {@code twitch:} or {@code kick:}, matching the message and channel id prefixes. */
  private static String prefix(ChatMessage message) {
    return message.source().name().toLowerCase(Locale.ROOT) + ":";
  }

  private static String normalize(String channel) {
    String key = channel.trim().toLowerCase(Locale.ROOT);
    if (!CHANNEL.matcher(key).matches()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid channel name: " + key);
    }
    return key;
  }
}
