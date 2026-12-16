CREATE TABLE traveldna.activities (
    id UUID PRIMARY KEY,
    trip_id UUID NOT NULL REFERENCES traveldna.trips(id),
    activity_date DATE NOT NULL,
    name VARCHAR(120) NOT NULL,
    start_time TIME WITHOUT TIME ZONE NOT NULL,
    notes VARCHAR(1000),
    CONSTRAINT activities_name_not_blank CHECK (length(trim(name)) > 0),
    CONSTRAINT activities_time_minute_precision CHECK (extract(second FROM start_time) = 0)
);

CREATE INDEX activities_trip_day_time_idx
    ON traveldna.activities (trip_id, activity_date, start_time, id);
