package io.meyer1994.feeds;

import static org.assertj.core.api.Assertions.assertThat;

import io.meyer1994.feeds.models.Part;
import java.util.List;
import org.junit.jupiter.api.Test;

class EmotesTest {
  private static final String TWITCH =
      "https://static-cdn.jtvnw.net/emoticons/v2/%s/default/dark/1.0";

  @Test
  void kickMarkersBecomeEmotes() {
    assertThat(Emotes.kick("hi [emote:37226:KEKW] there"))
        .containsExactly(
            Part.text("hi "),
            Part.emote("KEKW", "https://files.kick.com/emotes/37226/fullsize"),
            Part.text(" there"));
  }

  @Test
  void kickTextWithoutEmotesIsOnePart() {
    assertThat(Emotes.kick("plain")).containsExactly(Part.text("plain"));
  }

  @Test
  void twitchRangesBecomeEmotes() {
    assertThat(Emotes.twitch("Kappa hi Kappa", "25:0-4,9-13"))
        .containsExactly(
            Part.emote("Kappa", TWITCH.formatted("25")),
            Part.text(" hi "),
            Part.emote("Kappa", TWITCH.formatted("25")));
  }

  @Test
  void twitchRangesCountCodePointsNotChars() {
    // "😭" is two Java chars but one code point, so Kappa starts at 2
    assertThat(Emotes.twitch("😭 Kappa", "25:2-6"))
        .containsExactly(Part.text("😭 "), Part.emote("Kappa", TWITCH.formatted("25")));
  }

  @Test
  void twitchWithoutOrWithBadTagIsText() {
    assertThat(Emotes.twitch("hi", null)).containsExactly(Part.text("hi"));
    assertThat(Emotes.twitch("hi", "garbage")).isEqualTo(List.of(Part.text("hi")));
    assertThat(Emotes.twitch("hi", "25:0-40")).containsExactly(Part.text("hi"));
  }
}
