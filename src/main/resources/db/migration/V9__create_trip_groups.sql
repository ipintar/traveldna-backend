CREATE TABLE traveldna.trip_members (
    trip_id UUID NOT NULL REFERENCES traveldna.trips(id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    display_name VARCHAR(80) NOT NULL,
    joined_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT trip_member_name_not_blank CHECK (length(trim(display_name)) > 0),
    PRIMARY KEY (trip_id, user_id)
);
CREATE INDEX trip_members_user_trip_idx ON traveldna.trip_members(user_id, trip_id);
CREATE INDEX trip_members_joined_idx ON traveldna.trip_members(trip_id, joined_at, user_id);

-- One current invitation per trip bounds storage without an expiry-cleanup job.
CREATE TABLE traveldna.trip_invitations (
    trip_id UUID PRIMARY KEY REFERENCES traveldna.trips(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL
);

-- Removal blocks the current group code. Replacing the code clears these blocks as an explicit re-invitation.
CREATE TABLE traveldna.trip_member_blocks (
    trip_id UUID NOT NULL REFERENCES traveldna.trips(id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    PRIMARY KEY (trip_id, user_id)
);
