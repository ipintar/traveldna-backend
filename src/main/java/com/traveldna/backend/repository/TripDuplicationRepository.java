package com.traveldna.backend.repository;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class TripDuplicationRepository {
    private final JdbcClient jdbc;

    // Keep the full copy inside PostgreSQL; sorted UUID assignment preserves activity order at tied times.
    public void copyContents(UUID sourceId, UUID targetId, int dayShift) {
        jdbc.sql("""
                with originals as materialized (
                    select a.*, row_number() over (order by activity_date, start_time, id) as position
                    from traveldna.activities a where trip_id = :sourceId
                ), generated as materialized (
                    select gen_random_uuid() as id from originals
                ), mapping as materialized (
                    select o.id as old_id, g.id as new_id from originals o
                    join (select id, row_number() over (order by id) as position from generated) g
                      on g.position = o.position
                ), copied as (
                    insert into traveldna.activities
                        (id, trip_id, activity_date, name, start_time, notes, duration_minutes, category, link,
                         place_id, place_name, place_address, place_latitude, place_longitude)
                    select m.new_id, :targetId, o.activity_date + cast(:dayShift as integer), o.name,
                        o.start_time, o.notes, o.duration_minutes, o.category, o.link,
                        o.place_id, o.place_name, o.place_address, o.place_latitude, o.place_longitude
                    from originals o join mapping m on m.old_id = o.id
                    returning id
                )
                insert into traveldna.activity_connections (source_id, target_id, mode)
                select s.new_id, t.new_id, c.mode
                from traveldna.activity_connections c
                join mapping s on s.old_id = c.source_id
                join mapping t on t.old_id = c.target_id
                join copied cs on cs.id = s.new_id
                join copied ct on ct.id = t.new_id
                """)
                .param("sourceId", sourceId).param("targetId", targetId).param("dayShift", dayShift).update();
        jdbc.sql("""
                insert into traveldna.checklist_items(id, trip_id, text, completed, created_at)
                select gen_random_uuid(), :targetId, text, false, created_at
                from traveldna.checklist_items where trip_id = :sourceId
                """).param("sourceId", sourceId).param("targetId", targetId).update();
    }
}
