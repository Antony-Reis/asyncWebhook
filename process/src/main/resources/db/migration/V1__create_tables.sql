CREATE TABLE IF NOT EXISTS event_process (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id        UUID            NOT NULL,
    status          VARCHAR(30)     NOT NULL DEFAULT 'PROCESSING'
                                    CONSTRAINT chk_event_process_status
                                    CHECK (status IN ('PROCESSING', 'FAILED', 'SUCCESS')),
    payload         JSONB           NOT NULL,
    original_event  JSONB           NOT NULL,
    received_at     TIMESTAMPTZ     NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_event_process_event_id ON event_process (event_id);
CREATE INDEX IF NOT EXISTS idx_event_process_status ON event_process (status);
CREATE INDEX IF NOT EXISTS idx_event_process_received_at ON event_process (received_at);


CREATE TABLE IF NOT EXISTS event_process_dlq (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    process_id      UUID            NOT NULL,
    status          VARCHAR(30)     NOT NULL DEFAULT 'TO_PROCESS'
                                    CONSTRAINT chk_event_process_dlq_status
                                    CHECK (status IN ('TO_PROCESS', 'SUCCESS')),
    payload         JSONB           NOT NULL,
    url             TEXT,
    failed_at       TIMESTAMPTZ     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    type            VARCHAR(255)    NOT NULL,
    attempts        INT             NOT NULL DEFAULT 0,
    error_message   TEXT
);

-- Índices para otimização de consultas da tabela DLQ
CREATE INDEX IF NOT EXISTS idx_event_process_dlq_process_id ON event_process_dlq (process_id);
CREATE INDEX IF NOT EXISTS idx_event_process_dlq_status ON event_process_dlq (status);
CREATE INDEX IF NOT EXISTS idx_event_process_dlq_failed_at ON event_process_dlq (failed_at);
