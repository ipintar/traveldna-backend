ALTER TABLE traveldna.activities
    ADD COLUMN link VARCHAR(2048),
    ADD CONSTRAINT activities_link_valid CHECK (
        link IS NULL OR (length(trim(link)) > 0 AND link ~* '^https?://' AND link !~ '[[:space:][:cntrl:]]')
    );
