ALTER TABLE traveldna.notification_recipients
    ADD COLUMN dismissed_at TIMESTAMP WITH TIME ZONE;

-- Historical dismissals have no timestamp; give them the full grace period from this upgrade.
UPDATE traveldna.notification_recipients SET dismissed_at = statement_timestamp() WHERE dismissed;

ALTER TABLE traveldna.notification_recipients
    ADD CONSTRAINT notification_dismissal_timestamp CHECK (dismissed = (dismissed_at IS NOT NULL));

CREATE INDEX notification_recipients_read_expiry_idx
    ON traveldna.notification_recipients(read_at, notification_id, user_id)
    WHERE NOT dismissed AND read_at IS NOT NULL;
CREATE INDEX notification_recipients_dismissed_expiry_idx
    ON traveldna.notification_recipients(dismissed_at, notification_id, user_id) WHERE dismissed;
