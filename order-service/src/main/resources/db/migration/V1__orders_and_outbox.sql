CREATE TABLE orders (
    id UUID PRIMARY KEY,
    customer_email VARCHAR(254) NOT NULL,
    product_name VARCHAR(200) NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity BETWEEN 1 AND 1000),
    unit_price NUMERIC(11, 2) NOT NULL CHECK (unit_price > 0),
    total_amount NUMERIC(15, 2) NOT NULL CHECK (total_amount = quantity * unit_price),
    currency VARCHAR(3) NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE outbox_events (
    id UUID PRIMARY KEY,
    aggregate_id UUID NOT NULL REFERENCES orders(id),
    payload TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    published_at TIMESTAMPTZ,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL,
    last_error VARCHAR(255)
);
CREATE INDEX idx_outbox_pending ON outbox_events(next_attempt_at, created_at) WHERE published_at IS NULL;
