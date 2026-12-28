ALTER TABLE bookings
    ADD COLUMN status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'CANCELLED')),
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN changed_by_username VARCHAR(254) REFERENCES staff_accounts(username);

ALTER TABLE bookings DROP CONSTRAINT bookings_classroom_id_tstzrange_excl;
ALTER TABLE bookings ADD CONSTRAINT bookings_active_no_overlap EXCLUDE USING gist (
    classroom_id WITH =, tstzrange(starts_at, ends_at, '[)') WITH &&
) WHERE (status = 'ACTIVE');

-- Independent audit snapshots deliberately survive removal of a booking by maintenance SQL.
CREATE TABLE booking_history (
    booking_id UUID NOT NULL,
    version BIGINT NOT NULL,
    event VARCHAR(12) NOT NULL CHECK (event IN ('BASELINE', 'CREATED', 'CANCELLED', 'RESCHEDULED')),
    changed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    changed_by_username VARCHAR(254),
    customer_id UUID NOT NULL,
    booking_user_id UUID NOT NULL,
    classroom_id UUID NOT NULL,
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    comments TEXT,
    created_by_username VARCHAR(254),
    status VARCHAR(10) NOT NULL,
    PRIMARY KEY (booking_id, version)
);

-- Historical creation times are unknown; BASELINE means the snapshot was captured at migration.
INSERT INTO booking_history (booking_id, version, event, customer_id, booking_user_id,
    classroom_id, starts_at, ends_at, comments, created_by_username, status)
SELECT booking_id, version, 'BASELINE', customer_id, booking_user_id,
    classroom_id, starts_at, ends_at, comments, created_by_username, status FROM bookings;

CREATE FUNCTION record_booking_history() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO booking_history (booking_id, version, event, changed_by_username,
        customer_id, booking_user_id, classroom_id, starts_at, ends_at, comments, created_by_username, status)
    VALUES (NEW.booking_id, NEW.version,
        CASE WHEN TG_OP = 'INSERT' THEN 'CREATED'
             WHEN NEW.status = 'CANCELLED' THEN 'CANCELLED' ELSE 'RESCHEDULED' END,
        CASE WHEN TG_OP = 'INSERT' THEN NEW.created_by_username ELSE NEW.changed_by_username END,
        NEW.customer_id, NEW.booking_user_id, NEW.classroom_id, NEW.starts_at, NEW.ends_at,
        NEW.comments, NEW.created_by_username, NEW.status);
    RETURN NEW;
END;
$$;
CREATE TRIGGER bookings_history AFTER INSERT OR UPDATE ON bookings
    FOR EACH ROW EXECUTE FUNCTION record_booking_history();
