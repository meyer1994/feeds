package io.meyer1994.feeds;

import io.meyer1994.feeds.models.ChatMessage;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import reactor.core.publisher.Flux;

@Controller
public class Routes {
  private static final Pattern CHANNEL = Pattern.compile("[a-z0-9_-]{1,50}");
  private static final DateTimeFormatter TIME =
      DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

  private final Twitch twitch;
  private final Kick kick;
  private final TemplateEngine templates;
  private final Set<String> suggestions = new TreeSet<>();

  public Routes(
      Twitch twitch,
      Kick kick,
      TemplateEngine templates,
      @Value("${app.twitch.channels:}") Set<String> twitchChannels,
      @Value("${app.kick.channels:}") Set<String> kickChannels) {
    this.twitch = twitch;
    this.kick = kick;
    this.templates = templates;
    suggestions.addAll(twitchChannels);
    suggestions.addAll(kickChannels);
  }

  @GetMapping(path = "/", produces = MediaType.TEXT_HTML_VALUE)
  public String index(Model model) {
    model.addAttribute("channels", suggestions);
    return "index";
  }

  @GetMapping(path = "/s", produces = MediaType.TEXT_HTML_VALUE)
  public String selectChannel(@RequestParam(name = "channel", required = false) String channel) {
    if (channel == null || channel.isBlank()) {
      return "redirect:/";
    }
    return "redirect:/s/" + normalize(channel);
  }

  @GetMapping(path = "/s/{channel}", produces = MediaType.TEXT_HTML_VALUE)
  public String feed(@PathVariable("channel") String channel, Model model) {
    model.addAttribute("channel", normalize(channel));
    return "feed";
  }

  /** Merges Twitch and Kick chat for the channel and sends each message as an HTML SSE event. */
  @ResponseBody
  @GetMapping(path = "/s/{channel}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public Flux<ServerSentEvent<String>> events(@PathVariable("channel") String channel) {
    String key = normalize(channel);
    return Flux.merge(twitch.subscribe(key), kick.subscribe(key)).map(this::toEvent);
  }

  private ServerSentEvent<String> toEvent(ChatMessage message) {
    Context context = new Context(Locale.ROOT);
    context.setVariable("m", message);
    context.setVariable("time", TIME.format(message.timestamp()));
    String html = templates.process("feed", Set.of("chat-message"), context).strip();
    String id = message.source().name().toLowerCase(Locale.ROOT) + ":" + message.id();
    return ServerSentEvent.builder(html).id(id).build();
  }

  private static String normalize(String channel) {
    String key = channel.trim().toLowerCase(Locale.ROOT);
    if (!CHANNEL.matcher(key).matches()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid channel name");
    }
    return key;
  }
}
