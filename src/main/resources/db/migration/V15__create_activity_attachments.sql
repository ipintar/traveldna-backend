CREATE TABLE traveldna.activity_attachments (
 id UUID PRIMARY KEY,trip_id UUID NOT NULL REFERENCES traveldna.trips(id) ON DELETE CASCADE,
 activity_id UUID NOT NULL REFERENCES traveldna.activities(id) ON DELETE CASCADE,
 filename VARCHAR(120) NOT NULL,media_type VARCHAR(32) NOT NULL CHECK(media_type IN ('application/pdf','image/png','image/jpeg')),
 byte_size BIGINT NOT NULL CHECK(byte_size BETWEEN 1 AND 5242880),created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT statement_timestamp()
);
CREATE INDEX attachments_trip_activity_idx ON traveldna.activity_attachments(trip_id,activity_id,created_at,id);
CREATE TABLE traveldna.attachment_content (
 attachment_id UUID PRIMARY KEY REFERENCES traveldna.activity_attachments(id) ON DELETE CASCADE,
 data BYTEA NOT NULL CHECK(octet_length(data) BETWEEN 1 AND 5242880)
);
