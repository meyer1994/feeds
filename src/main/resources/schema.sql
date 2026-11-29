-- Every chat message the app receives, once per message (not per viewer).
CREATE TABLE IF NOT EXISTS chat_message (
    id          BIGSERIAL PRIMARY KEY,
    source      TEXT        NOT NULL,  -- TWITCH | KICK
    channel     TEXT        NOT NULL,
    message_id  TEXT        NOT NULL,  -- platform message id
    user_id     TEXT,
    username    TEXT        NOT NULL,
    text        TEXT        NOT NULL,
    sent_at     TIMESTAMPTZ NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (source, message_id)
);

CREATE INDEX IF NOT EXISTS chat_message_channel_sent_at
    ON chat_message (source, channel, sent_at DESC);
