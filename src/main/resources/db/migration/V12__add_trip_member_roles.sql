ALTER TABLE traveldna.trip_members
    ADD COLUMN role VARCHAR(10) NOT NULL DEFAULT 'VIEWER',
    ADD CONSTRAINT trip_member_role_valid CHECK (role IN ('EDITOR', 'VIEWER'));
