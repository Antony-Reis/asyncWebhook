CREATE TABLE endpoints
(
    id                BIGSERIAL PRIMARY KEY,
    url               VARCHAR(300) NOT NULL,
    name              VARCHAR(100),
    subscribed_events VARCHAR(100)[],
    created_at TIMESTAMP NOT NULL,
    active BOOLEAN DEFAULT TRUE
);