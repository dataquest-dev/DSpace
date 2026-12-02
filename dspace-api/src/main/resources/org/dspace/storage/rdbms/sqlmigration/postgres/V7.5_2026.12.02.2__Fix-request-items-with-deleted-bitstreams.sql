--
-- The contents of this file are subject to the license and copyright
-- detailed in the LICENSE and NOTICE files at the root of the source
-- tree and available online at
--
-- http://www.dspace.org/license/
--

-- Backport of upstream V7.6_2025.10.29__Fix-request-items-with-deleted-bitstreams.sql.
-- Numbered in the 7.5 line so that the 7.6 migrations of a later upgrade still run in order.
-- The script is idempotent, so the upstream copy running again during that upgrade is harmless.
-- Keep this file in every later TUL code base. If it goes missing, Flyway stops with "Detected
-- applied migration not resolved locally"; run `dspace database repair` once to clear that.

DELETE
FROM requestitem
WHERE bitstream_id IN
      (SELECT bs.uuid
       FROM bitstream AS bs
       WHERE bs.deleted IS TRUE)
