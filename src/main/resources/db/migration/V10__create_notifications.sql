CREATE TABLE traveldna.notifications (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    trip_id UUID NOT NULL REFERENCES traveldna.trips(id) ON DELETE CASCADE,
    activity_id UUID,
    target_date DATE,
    title VARCHAR(120) NOT NULL,
    message VARCHAR(2000) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT statement_timestamp()
);
CREATE INDEX notifications_trip_idx ON traveldna.notifications(trip_id, id);

CREATE TABLE traveldna.notification_recipients (
    notification_id BIGINT NOT NULL REFERENCES traveldna.notifications(id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    read_at TIMESTAMP WITH TIME ZONE,
    dismissed BOOLEAN NOT NULL DEFAULT false,
    PRIMARY KEY (notification_id, user_id)
);
CREATE INDEX notification_recipients_inbox_idx
    ON traveldna.notification_recipients(user_id, notification_id DESC) WHERE NOT dismissed;
CREATE INDEX notification_recipients_unread_idx
    ON traveldna.notification_recipients(user_id, notification_id) WHERE NOT dismissed AND read_at IS NULL;
