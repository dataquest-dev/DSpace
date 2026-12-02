--
-- The contents of this file are subject to the license and copyright
-- detailed in the LICENSE and NOTICE files at the root of the source
-- tree and available online at
--
-- http://www.dspace.org/license/
--

-- Backport of upstream V7.6_2023.10.12__Fix-deleted-primary-bitstreams.sql.
-- Numbered in the 7.5 line so that the 7.6 migrations of a later upgrade still run in order.
-- The script is idempotent, so the upstream copy running again during that upgrade is harmless.
-- Keep this file in every later TUL code base. If it goes missing, Flyway stops with "Detected
-- applied migration not resolved locally"; run `dspace database repair` once to clear that.

BEGIN;

-- Unset any primary bitstream that is marked as deleted
UPDATE bundle
SET primary_bitstream_id = NULL
WHERE primary_bitstream_id IN
    ( SELECT bs.uuid
           FROM bitstream AS bs
           INNER JOIN bundle as bl ON bs.uuid = bl.primary_bitstream_id
           WHERE bs.deleted IS TRUE );

-- Unset any primary bitstream that don't belong to bundle's bitstream list.
-- Checked per bundle: the upstream version matched by bitstream UUID only, so a bitstream that is
-- a valid primary in one bundle was also cleared there when another bundle pointed at it wrongly.
UPDATE bundle AS bl
SET primary_bitstream_id = NULL
WHERE bl.primary_bitstream_id IS NOT NULL
    AND NOT EXISTS
        ( SELECT 1
               FROM bundle2bitstream AS b2b
               WHERE b2b.bundle_id = bl.uuid
                   AND b2b.bitstream_id = bl.primary_bitstream_id );

COMMIT;
