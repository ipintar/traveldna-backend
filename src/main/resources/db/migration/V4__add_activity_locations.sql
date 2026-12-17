ALTER TABLE traveldna.activities
    ADD COLUMN place_id VARCHAR(1024),
    ADD COLUMN place_name VARCHAR(200),
    ADD COLUMN place_address VARCHAR(500),
    ADD COLUMN place_latitude NUMERIC(12,9),
    ADD COLUMN place_longitude NUMERIC(12,9),
    ADD CONSTRAINT activities_location_complete CHECK (
        (place_id IS NULL AND place_name IS NULL AND place_address IS NULL
            AND place_latitude IS NULL AND place_longitude IS NULL)
        OR (place_id IS NOT NULL AND length(trim(place_id)) > 0
            AND place_name IS NOT NULL AND length(trim(place_name)) > 0
            AND place_address IS NOT NULL AND length(trim(place_address)) > 0
            AND place_latitude IS NOT NULL AND place_latitude BETWEEN -90 AND 90
            AND place_longitude IS NOT NULL AND place_longitude BETWEEN -180 AND 180)
    );
