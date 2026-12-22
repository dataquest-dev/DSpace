/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.storage.rdbms;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.dspace.AbstractDSpaceTest;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.Test;

/**
 * Tests for {@link DatabaseUtils#getIgnoredMigrationsError(MigrationInfo[])}.
 */
public class DatabaseUtilsTest extends AbstractDSpaceTest {

    private MigrationInfo migration(String version, String description, MigrationState state) {
        MigrationInfo info = mock(MigrationInfo.class);
        when(info.getVersion()).thenReturn(MigrationVersion.fromVersion(version));
        when(info.getDescription()).thenReturn(description);
        when(info.getState()).thenReturn(state);
        return info;
    }

    @Test
    public void namesIgnoredMigrations() {
        String error = DatabaseUtils.getIgnoredMigrationsError(new MigrationInfo[] {
            migration("7.6.2024.03.07", "set eperson process nullable", MigrationState.SUCCESS),
            migration("7.6.2026.08.11", "Normalize metadata language", MigrationState.IGNORED),
            migration("7.6.2026.11.12", "Handle unique index", MigrationState.IGNORED),
            migration("9.0.2025.03.12", "Last migration", MigrationState.SUCCESS),
            migration("9.3.2026.12.01", "New migration", MigrationState.PENDING),
        });

        assertThat(error, containsString("7.6.2026.08.11 Normalize metadata language"));
        assertThat(error, containsString("7.6.2026.11.12 Handle unique index"));
        assertThat(error, containsString("dspace database migrate ignored"));
        assertThat(error, not(containsString("7.6.2024.03.07")));
        assertThat(error, not(containsString("9.3.2026.12.01")));
        assertThat(error, not(containsString("skip")));
    }

    @Test
    public void returnsNothingWithoutIgnoredMigrations() {
        assertNull(DatabaseUtils.getIgnoredMigrationsError(new MigrationInfo[] {
            migration("7.6.2024.03.07", "set eperson process nullable", MigrationState.SUCCESS),
            migration("7.6.2025.11.01", "set eperson process nullable", MigrationState.MISSING_SUCCESS),
            migration("8.0.2023.08.07", "Below baseline", MigrationState.BELOW_BASELINE),
            migration("9.3.2026.12.01", "New migration", MigrationState.PENDING),
            migration("10.0.2027.01.01", "Future migration", MigrationState.FUTURE_SUCCESS),
        }));
        assertNull(DatabaseUtils.getIgnoredMigrationsError(new MigrationInfo[0]));
    }
}
