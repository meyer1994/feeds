package io.meyer1994.feeds;

import io.meyer1994.feeds.models.ChatMessage;
import io.meyer1994.feeds.models.ChatMessageKick;
import io.meyer1994.feeds.models.ChatMessageTwitch;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

/**
 * Thin persistence layer: saves each chat message to Postgres without blocking the caller. Failures
 * are logged and never interrupt the chat stream.
 */
@Service
public class ChatStore {
  private static final Logger LOG = LoggerFactory.getLogger(ChatStore.class);

  private static final String INSERT =
      """
      INSERT INTO chat_message (source, channel, message_id, user_id, username, text, sent_at)
      VALUES (:source, :channel, :messageId, :userId, :username, :text, :sentAt)
      ON CONFLICT (source, message_id) DO NOTHING
      """;

  private final DatabaseClient db;

  public ChatStore(DatabaseClient db) {
    this.db = db;
  }

  /** Saves the message in the background and returns it unchanged, so callers can pass it on. */
  public <T extends ChatMessage> T save(T message) {
    insert(message)
        .subscribe(
            null,
            error -> LOG.warn("Could not save {} message: {}", message.source(), error.toString()));
    return message;
  }

  Mono<Long> insert(ChatMessage message) {
    if (message.id() == null) {
      return Mono.empty(); // nothing to de-duplicate on
    }

    DatabaseClient.GenericExecuteSpec spec =
        db.sql(INSERT)
            .bind("source", message.source().name())
            .bind("channel", message.channel())
            .bind("messageId", message.id())
            .bind("username", message.username())
            .bind("text", message.text())
            .bind("sentAt", OffsetDateTime.ofInstant(message.timestamp(), ZoneOffset.UTC));

    String userId = userId(message);
    spec = userId == null ? spec.bindNull("userId", String.class) : spec.bind("userId", userId);

    return spec.fetch().rowsUpdated();
  }

  private static String userId(ChatMessage message) {
    return switch (message) {
      case ChatMessageTwitch m -> m.userId();
      case ChatMessageKick m -> String.valueOf(m.userId());
    };
  }
}
