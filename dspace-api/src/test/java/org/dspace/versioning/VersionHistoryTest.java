/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.versioning;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public class VersionHistoryTest {

    @Test
    public void historyIsNotEqualToNull() {
        VersionHistory history = new VersionHistory();

        assertEquals(history, history);
        assertNotEquals(history, null);
    }
}
