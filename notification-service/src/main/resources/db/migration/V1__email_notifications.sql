-- This durable email queue is also the inbox: event_id and order_id deduplicate delivery.
CREATE TABLE email_notifications (
    id UUID PRIMARY KEY,
    event_id UUID NOT NULL UNIQUE,
    order_id UUID NOT NULL UNIQUE,
    recipient VARCHAR(254) NOT NULL,
    subject VARCHAR(255) NOT NULL,
    body TEXT NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    created_at TIMESTAMPTZ NOT NULL,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    sent_at TIMESTAMPTZ,
    last_error VARCHAR(255),
    CHECK ((status = 'SENT') = (sent_at IS NOT NULL))
);
CREATE INDEX idx_email_pending ON email_notifications(next_attempt_at, created_at) WHERE status = 'PENDING';
