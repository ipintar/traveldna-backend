CREATE TABLE traveldna.activity_connections (
    source_id UUID PRIMARY KEY REFERENCES traveldna.activities(id) ON DELETE CASCADE,
    target_id UUID NOT NULL REFERENCES traveldna.activities(id) ON DELETE CASCADE,
    mode VARCHAR(16) NOT NULL CHECK (mode IN ('WALK', 'CAR', 'BUS', 'FLIGHT', 'BOAT')),
    CONSTRAINT activity_connections_different_endpoints CHECK (source_id <> target_id)
);

CREATE INDEX activity_connections_target_idx ON traveldna.activity_connections(target_id);
