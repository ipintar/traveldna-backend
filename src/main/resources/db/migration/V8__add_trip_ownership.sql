-- Existing local trips remain unassigned and inaccessible until explicitly adopted by their developer.
ALTER TABLE traveldna.trips ADD COLUMN owner_id UUID;
CREATE INDEX trips_owner_start_name_idx ON traveldna.trips(owner_id, start_date, name, id);
-- Preserve legacy rows while requiring ownership on every new trip.
ALTER TABLE traveldna.trips ADD CONSTRAINT trips_owner_required CHECK (owner_id IS NOT NULL) NOT VALID;
