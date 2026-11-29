package io.meyer1994.feeds;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.philippheuer.events4j.core.EventManager;
import com.github.twitch4j.chat.ITwitchChat;
import org.junit.jupiter.api.Test;

class TwitchTest {

  @Test
  void joinsOnceAndLeavesAfterLastSubscriber() {
    ITwitchChat chat = mock(ITwitchChat.class);
    EventManager events = new EventManager();
    events.autoDiscovery();
    when(chat.getEventManager()).thenReturn(events);
    Twitch twitch = new Twitch(chat);

    var first = twitch.stream("Cellbit").subscribe();
    var second = twitch.stream("cellbit").subscribe();
    verify(chat, times(1)).joinChannel("cellbit");

    first.dispose();
    verify(chat, never()).leaveChannel("cellbit");

    second.dispose();
    verify(chat, times(1)).leaveChannel("cellbit");

    twitch.stream("cellbit").subscribe().dispose();
    verify(chat, times(2)).joinChannel("cellbit");
    verify(chat, times(2)).leaveChannel("cellbit");
  }
}
