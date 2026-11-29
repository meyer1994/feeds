package io.meyer1994.feeds;

import io.meyer1994.feeds.models.ChatMessage;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.thymeleaf.spring6.context.webflux.ReactiveDataDriverContextVariable;
import reactor.core.publisher.Flux;

@Controller
public class Routes {
  private static final Pattern CHANNEL = Pattern.compile("[a-z0-9_-]{1,50}");

  private final Twitch twitch;
  private final Kick kick;
  private final Set<String> suggestions = new TreeSet<>();

  public Routes(
      Twitch twitch,
      Kick kick,
      @Value("${app.twitch.channels:}") Set<String> twitchChannels,
      @Value("${app.kick.channels:}") Set<String> kickChannels) {
    this.twitch = twitch;
    this.kick = kick;
    suggestions.addAll(twitchChannels);
    suggestions.addAll(kickChannels);
  }

  @GetMapping(path = "/", produces = MediaType.TEXT_HTML_VALUE)
  public String index(Model model) {
    model.addAttribute("channels", suggestions);
    model.addAttribute("feed", false);
    return "index";
  }

  @GetMapping(path = "/c", produces = MediaType.TEXT_HTML_VALUE)
  public String selectChannel(@RequestParam(name = "channel", required = false) String channel) {
    if (channel == null || channel.isBlank()) {
      return "redirect:/";
    }
    return "redirect:/c/" + normalize(channel);
  }

  /**
   * Streams the channel page: Thymeleaf renders the page head, then one {@code chat-message} per
   * element of the merged flux, flushing each to the browser as it arrives.
   */
  @GetMapping(path = "/c/{channel}", produces = MediaType.TEXT_HTML_VALUE)
  public String channel(@PathVariable("channel") String channel, Model model) {
    String key = normalize(channel);
    Flux<ChatMessage> messages =
        Flux.merge(
            twitch.stream(key).cast(ChatMessage.class).onErrorResume(e -> Flux.empty()),
            kick.stream(key).cast(ChatMessage.class).onErrorResume(e -> Flux.empty()));
    model.addAttribute("feed", true);
    model.addAttribute("channel", key);
    model.addAttribute("messages", new ReactiveDataDriverContextVariable(messages, 1));
    return "index";
  }

  private static String normalize(String channel) {
    String key = channel.trim().toLowerCase(Locale.ROOT);
    if (!CHANNEL.matcher(key).matches()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid channel name");
    }
    return key;
  }
}
