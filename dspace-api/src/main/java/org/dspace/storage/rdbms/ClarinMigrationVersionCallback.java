/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.storage.rdbms;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;

/**
 * Flyway callback which renames, in the migration history table, migrations that CLARIN-DSpace 7.6 (clarin-v7)
 * and earlier DSpace 9 builds recorded under a different version than the one used in this code.
 * <P>
 * The SQL of each migration is the same under both versions, so only the version and the script name of the
 * history row change (the checksum stays valid). Without this, Flyway validation fails on such databases
 * because the recorded version has no migration file ("not resolved locally"), and the migration under the
 * new version would run a second time.
 * <P>
 * It runs before validate, info and repair, so it is applied before Flyway compares the history with the
 * migration files. It does nothing on databases which have nothing to rename.
 */
public class ClarinMigrationVersionCallback implements Callback {

    private static final Logger log = LogManager.getLogger(ClarinMigrationVersionCallback.class);

    /**
     * { recorded version, recorded script, version in this code, script in this code }.
     * The recorded script is matched too, so that a future migration which reuses one of these
     * versions is never touched.
     */
    private static final String[][] RENAMED = {
        {"7.6.2025.11.01", "V7.6_2025.11.01__set_eperson_process_nullable.sql",
            "7.6.2024.03.07", "V7.6_2024.03.07__set_eperson_process_nullable.sql"},
        {"7.6.2025.11.02", "V7.6_2025.11.02__process_eperson_constraint.sql",
            "7.6.2024.05.07", "V7.6_2024.05.07__process_eperson_constraint.sql"},
        {"7.6.2025.11.03", "V7.6_2025.11.03__workspaceitem_add_item_id_unique_constraint.sql",
            "7.6.2024.12.17", "V7.6_2024.12.17__workspaceitem_add_item_id_unique_constraint.sql"},
        {"7.6.2025.11.04", "V7.6_2025.11.04__Create_table_report_result.sql",
            "7.6.2025.06.03", "V7.6_2025.06.03__Create_table_report_result.sql"},
        {"9.0.2026.10.25", "V9.0_2026.10.25__Clear_verification_tokens.sql",
            "7.6.2026.10.25", "V7.6_2026.10.25__Clear_verification_tokens.sql"},
    };

    /**
     * { version, script } of migrations for which "database repair" may have recorded a DELETE row
     * because their file was missing in an earlier build. They were applied, so the DELETE row is removed.
     */
    private static final String[][] REPAIRED = {
        {"7.6.2025.11.01", "V7.6_2025.11.01__set_eperson_process_nullable.sql"},
        {"7.6.2025.11.02", "V7.6_2025.11.02__process_eperson_constraint.sql"},
        {"7.6.2025.11.03", "V7.6_2025.11.03__workspaceitem_add_item_id_unique_constraint.sql"},
        {"7.6.2025.11.04", "V7.6_2025.11.04__Create_table_report_result.sql"},
        {"7.6.2026.08.11", "V7.6_2026.08.11__Normalize_metadata_language.sql"},
        {"7.6.2026.10.25", "V7.6_2026.10.25__Clear_verification_tokens.sql"},
        {"9.0.2026.10.25", "V9.0_2026.10.25__Clear_verification_tokens.sql"},
    };

    @Override
    public boolean supports(Event event, Context context) {
        return event == Event.BEFORE_VALIDATE || event == Event.BEFORE_INFO || event == Event.BEFORE_REPAIR;
    }

    @Override
    public boolean canHandleInTransaction(Event event, Context context) {
        return true;
    }

    @Override
    public void handle(Event event, Context context) {
        Connection connection = context.getConnection();
        String table = context.getConfiguration().getTable();
        if (!DatabaseUtils.tableExists(connection, table, true)) {
            return;
        }
        // Flyway creates the history table and its columns with lower-case names, quoted in H2.
        String t = "\"" + table + "\"";
        try {
            int changed = 0;
            for (String[] r : REPAIRED) {
                changed += update(connection, "DELETE FROM " + t
                    + " WHERE \"type\" = 'DELETE' AND \"version\" = ? AND \"script\" = ?", r[0], r[1]);
            }
            for (String[] r : RENAMED) {
                changed += update(connection, "UPDATE " + t + " SET \"version\" = ?, \"script\" = ?"
                    + " WHERE \"version\" = ? AND \"script\" = ? AND \"type\" = 'SQL'"
                    + " AND NOT EXISTS (SELECT 1 FROM " + t + " x WHERE x.\"version\" = ?)",
                                  r[2], r[3], r[0], r[1], r[2]);
                // Applied under both versions: keep the row of the version this code knows.
                changed += update(connection, "DELETE FROM " + t + " WHERE \"version\" = ? AND \"script\" = ?",
                                  r[0], r[1]);
            }
            if (changed > 0) {
                log.info("Renamed {} migration history row(s) to the migration versions used by this code", changed);
            }
        } catch (SQLException e) {
            throw new RuntimeException("Unable to rename migration versions in " + table, e);
        }
    }

    private int update(Connection connection, String sql, String... params) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                statement.setString(i + 1, params[i]);
            }
            return statement.executeUpdate();
        }
    }

    @Override
    public String getCallbackName() {
        return ClarinMigrationVersionCallback.class.getSimpleName();
    }
}
