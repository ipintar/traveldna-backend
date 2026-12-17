ALTER TABLE traveldna.activities
    ADD COLUMN duration_minutes INTEGER,
    ADD COLUMN category VARCHAR(32),
    ADD CONSTRAINT activities_duration_valid CHECK (duration_minutes BETWEEN 1 AND 1440),
    ADD CONSTRAINT activities_category_valid CHECK (
        category IN ('SIGHTSEEING', 'FOOD_DRINK', 'TRANSPORT', 'ACCOMMODATION', 'SHOPPING', 'OTHER')
    );
