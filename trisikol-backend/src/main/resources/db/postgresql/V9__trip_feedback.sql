CREATE TABLE ride_feedback (
    ride_id BIGINT PRIMARY KEY,
    stars INTEGER,
    skipped BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    FOREIGN KEY (ride_id) REFERENCES rides(id),
    CONSTRAINT valid_ride_feedback CHECK (
        (skipped = TRUE AND stars IS NULL) OR
        (skipped = FALSE AND stars IS NOT NULL AND stars BETWEEN 1 AND 5)
    )
);
