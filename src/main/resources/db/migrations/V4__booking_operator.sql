-- Preserve historical bookings with unknown creators; booking contacts remain unchanged.
ALTER TABLE bookings
    ADD COLUMN created_by_username VARCHAR(254)
        REFERENCES staff_accounts(username);
