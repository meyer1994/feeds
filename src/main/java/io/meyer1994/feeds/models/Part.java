package io.meyer1994.feeds.models;

import lombok.Value;

/** A piece of a chat message: plain text, or an emote image ({@code emoteUrl} set). */
@Value
public class Part {
  String text;
  String emoteUrl;

  public static Part text(String text) {
    return new Part(text, null);
  }

  public static Part emote(String name, String url) {
    return new Part(name, url);
  }

  public boolean isEmote() {
    return emoteUrl != null;
  }
}
