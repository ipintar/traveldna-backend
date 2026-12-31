ALTER TABLE traveldna.trips ADD COLUMN expense_currency VARCHAR(3) NOT NULL DEFAULT 'EUR';
CREATE TABLE traveldna.expenses (
 id UUID PRIMARY KEY, trip_id UUID NOT NULL REFERENCES traveldna.trips(id) ON DELETE CASCADE,
 name VARCHAR(120) NOT NULL CHECK(length(trim(name))>0), amount NUMERIC(15,3) NOT NULL CHECK(amount>0),
 category VARCHAR(24) NOT NULL CHECK(category IN ('TRANSPORT','ACCOMMODATION','FOOD','ACTIVITIES','SHOPPING','OTHER')),
 created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT statement_timestamp()
);
CREATE INDEX expenses_trip_order_idx ON traveldna.expenses(trip_id,created_at,id);
