CREATE TABLE booking_series (
    series_id UUID PRIMARY KEY,
    frequency VARCHAR(10) NOT NULL CHECK (frequency IN ('DAILY', 'WEEKLY', 'MONTHLY')),
    occurrence_count INTEGER NOT NULL CHECK (occurrence_count BETWEEN 1 AND 366),
    time_zone VARCHAR(255) NOT NULL
);
CREATE TABLE booking_series_occurrences (
    series_id UUID NOT NULL REFERENCES booking_series(series_id),
    occurrence_index INTEGER NOT NULL CHECK (occurrence_index >= 0),
    booking_id UUID NOT NULL UNIQUE REFERENCES bookings(booking_id),
    PRIMARY KEY (series_id, occurrence_index)
);
