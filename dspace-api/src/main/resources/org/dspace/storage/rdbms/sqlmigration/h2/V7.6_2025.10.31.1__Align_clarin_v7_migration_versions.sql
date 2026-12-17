--
-- The contents of this file are subject to the license and copyright
-- detailed in the LICENSE and NOTICE files at the root of the source
-- tree and available online at
--
-- http://www.dspace.org/license/
--

-- The same migration can be recorded under two versions: the upstream DSpace one and the one used
-- by CLARIN-DSpace 7.6 (clarin-v7). If one of them was applied, record the other one as applied too,
-- so that its SQL does not run a second time. Does nothing on databases that applied neither.
-- Flyway creates the history table with quoted lower-case names in H2.
-- installed_rank skips MAX + 1, which Flyway uses for this migration itself.
INSERT INTO "schema_version" ("installed_rank", "version", "description", "type", "script", "checksum", "installed_by",
                            "execution_time", "success")
SELECT (SELECT COALESCE(MAX("installed_rank"), 0) + 1 FROM "schema_version") + ROW_NUMBER() OVER (ORDER BY p.version),
       p.version, p.description, 'SQL', p.script, p.checksum, CURRENT_USER, 0, TRUE
FROM (VALUES
    ('7.6.2024.03.07', '7.6.2025.11.01', 'set eperson process nullable', 'V7.6_2025.11.01__set_eperson_process_nullable.sql', -1718815514),
    ('7.6.2025.11.01', '7.6.2024.03.07', 'set eperson process nullable', 'V7.6_2024.03.07__set_eperson_process_nullable.sql', -1718815514),
    ('7.6.2024.05.07', '7.6.2025.11.02', 'process eperson constraint', 'V7.6_2025.11.02__process_eperson_constraint.sql', 160958489),
    ('7.6.2025.11.02', '7.6.2024.05.07', 'process eperson constraint', 'V7.6_2024.05.07__process_eperson_constraint.sql', 160958489),
    ('7.6.2024.12.17', '7.6.2025.11.03', 'workspaceitem add item id unique constraint', 'V7.6_2025.11.03__workspaceitem_add_item_id_unique_constraint.sql', 1404983590),
    ('7.6.2025.11.03', '7.6.2024.12.17', 'workspaceitem add item id unique constraint', 'V7.6_2024.12.17__workspaceitem_add_item_id_unique_constraint.sql', 1404983590),
    ('7.6.2025.06.03', '7.6.2025.11.04', 'Create table report result', 'V7.6_2025.11.04__Create_table_report_result.sql', -1509726836),
    ('7.6.2025.11.04', '7.6.2025.06.03', 'Create table report result', 'V7.6_2025.06.03__Create_table_report_result.sql', -1509726836),
    ('9.0.2026.10.25', '7.6.2026.10.25', 'Clear verification tokens', 'V7.6_2026.10.25__Clear_verification_tokens.sql', 1926198849),
    ('7.6.2026.10.25', '9.0.2026.10.25', 'Clear verification tokens', 'V9.0_2026.10.25__Clear_verification_tokens.sql', 1926198849)
) AS p (applied_version, version, description, script, checksum)
WHERE EXISTS (SELECT 1 FROM "schema_version" s
              WHERE s."version" = p.applied_version AND s."type" = 'SQL' AND s."success")
  AND NOT EXISTS (SELECT 1 FROM "schema_version" s
                  WHERE s."version" = p.version AND s."type" <> 'DELETE' AND s."success"
                    AND NOT EXISTS (SELECT 1 FROM "schema_version" n
                                    WHERE n."version" = s."version" AND n."installed_rank" > s."installed_rank"));
