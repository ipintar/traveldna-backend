CREATE TABLE traveldna.checklist_items (
    id UUID PRIMARY KEY,
    trip_id UUID NOT NULL REFERENCES traveldna.trips(id) ON DELETE CASCADE,
    text VARCHAR(200) NOT NULL,
    completed BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT statement_timestamp(),
    CONSTRAINT checklist_text_not_blank CHECK (length(trim(text)) > 0)
);
CREATE INDEX checklist_trip_order_idx ON traveldna.checklist_items(trip_id, created_at, id);
