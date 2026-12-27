CREATE TABLE push_subscriptions (
    endpoint_hash CHAR(64) PRIMARY KEY,
    user_id BIGINT NOT NULL,
    endpoint TEXT NOT NULL,
    p256dh VARCHAR(200) NOT NULL,
    auth_secret VARCHAR(100) NOT NULL,
    INDEX idx_push_user (user_id)
);
CREATE TABLE push_wicket_events (
    match_id VARCHAR(64) NOT NULL,
    seq BIGINT NOT NULL,
    PRIMARY KEY (match_id, seq)
);
