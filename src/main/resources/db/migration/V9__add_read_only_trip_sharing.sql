CREATE TABLE traveldna.trip_members (
    trip_id UUID NOT NULL REFERENCES traveldna.trips(id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    PRIMARY KEY (trip_id, user_id)
);
CREATE INDEX trip_members_user_trip_idx ON traveldna.trip_members(user_id, trip_id);

-- One current invitation per trip bounds storage without an expiry-cleanup job.
CREATE TABLE traveldna.trip_invitations (
    trip_id UUID PRIMARY KEY REFERENCES traveldna.trips(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    accepted_by UUID
);
