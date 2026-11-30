package io.meyer1994.feeds;

import io.meyer1994.feeds.models.Part;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Splits chat text into text and native platform emote parts. */
final class Emotes {
  private static final Pattern KICK = Pattern.compile("\\[emote:(\\d+):([^\\]]*)]");
  private static final String KICK_URL = "https://files.kick.com/emotes/%s/fullsize";
  private static final String TWITCH_URL =
      "https://static-cdn.jtvnw.net/emoticons/v2/%s/default/dark/1.0";

  private Emotes() {}

  /** Kick inlines emotes in the text as {@code [emote:37226:KEKW]}. */
  static List<Part> kick(String text) {
    List<Part> parts = new ArrayList<>();
    Matcher m = KICK.matcher(text);
    int last = 0;
    while (m.find()) {
      addText(parts, text.substring(last, m.start()));
      parts.add(Part.emote(m.group(2), String.format(KICK_URL, m.group(1))));
      last = m.end();
    }
    addText(parts, text.substring(last));
    return parts;
  }

  /**
   * Twitch sends an {@code emotes} tag like {@code 25:0-4,12-16/1902:6-10}: emote id, then
   * inclusive ranges. Ranges count Unicode code points, not Java chars, so emoji before an emote
   * don't shift it.
   */
  static List<Part> twitch(String text, String tag) {
    if (tag == null || tag.isBlank()) {
      return List.of(Part.text(text));
    }
    // start code point -> {end code point (inclusive), emote id}
    TreeMap<Integer, String[]> emotes = new TreeMap<>();
    try {
      for (String emote : tag.split("/")) {
        String[] idAndRanges = emote.split(":", 2);
        for (String range : idAndRanges[1].split(",")) {
          String[] bounds = range.split("-", 2);
          emotes.put(Integer.parseInt(bounds[0]), new String[] {bounds[1], idAndRanges[0]});
        }
      }
    } catch (RuntimeException e) {
      return List.of(Part.text(text)); // malformed tag: show the text as is
    }

    int[] codePoints = text.codePoints().toArray();
    List<Part> parts = new ArrayList<>();
    int last = 0;
    for (var entry : emotes.entrySet()) {
      int start = entry.getKey();
      int end = Integer.parseInt(entry.getValue()[0]);
      if (start < last || end < start || end >= codePoints.length) {
        continue; // overlapping or out of range: leave it as text
      }
      addText(parts, new String(codePoints, last, start - last));
      String name = new String(codePoints, start, end - start + 1);
      parts.add(Part.emote(name, String.format(TWITCH_URL, entry.getValue()[1])));
      last = end + 1;
    }
    addText(parts, new String(codePoints, last, codePoints.length - last));
    return parts;
  }

  private static void addText(List<Part> parts, String text) {
    if (!text.isEmpty()) {
      parts.add(Part.text(text));
    }
  }
}
