--
-- The contents of this file are subject to the license and copyright
-- detailed in the LICENSE and NOTICE files at the root of the source
-- tree and available online at
--
-- http://www.dspace.org/license/
--

-- Backport of upstream V7.6_2025.10.29__Fix-request-items-with-deleted-bitstreams.sql.
-- Renumbered above the newest dtq-dev migration: Flyway does not run a pending migration whose version
-- is lower than the newest applied one, so the upstream number would never run on existing databases.
-- The DELETE is idempotent, so a fresh database that gets both copies is fine. A later code base
-- without this file needs `dspace database repair` once for a database that already ran it.

DELETE
FROM requestitem
WHERE bitstream_id IN
      (SELECT bs.uuid
       FROM bitstream AS bs
       WHERE bs.deleted IS TRUE)
