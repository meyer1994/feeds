package io.meyer1994.feeds;

import com.github.twitch4j.chat.ITwitchChat;
import com.github.twitch4j.chat.TwitchChatBuilder;
import com.pusher.client.Pusher;
import com.pusher.client.PusherOptions;
import com.pusher.client.connection.ConnectionEventListener;
import com.pusher.client.connection.ConnectionStateChange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class App {
  private static final Logger LOG = LoggerFactory.getLogger(App.class);

  public static void main(String[] args) {
    SpringApplication.run(App.class, args);
  }

  /** Anonymous, read-only Twitch chat connection shared by all channels. */
  @Bean(destroyMethod = "close")
  ITwitchChat twitchChat() {
    return TwitchChatBuilder.builder().withAutoJoinOwnChannel(false).build();
  }

  /** Kick's public Pusher WebSocket connection shared by all channels. */
  @Bean(destroyMethod = "disconnect")
  Pusher pusher() {
    Pusher pusher =
        new Pusher(
            "32cbd69e4b950bf97679",
            new PusherOptions().setHost("ws-us2.pusher.com").setUseTLS(true));
    pusher.connect(
        new ConnectionEventListener() {
          @Override
          public void onConnectionStateChange(ConnectionStateChange change) {
            LOG.info("Kick WebSocket {}", change.getCurrentState());
          }

          @Override
          public void onError(String message, String code, Exception exception) {
            LOG.warn("Kick WebSocket error: {}", message, exception);
          }
        });
    return pusher;
  }
}
