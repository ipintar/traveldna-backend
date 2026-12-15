CREATE TABLE traveldna.trips (
    id UUID PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    CONSTRAINT trips_name_not_blank CHECK (length(trim(name)) > 0),
    CONSTRAINT trips_date_range_valid CHECK (end_date >= start_date)
);
