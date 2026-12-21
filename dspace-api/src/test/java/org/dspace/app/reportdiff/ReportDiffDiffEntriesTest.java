/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.reportdiff;

import static org.junit.Assert.assertEquals;

import java.util.List;
import java.util.stream.Collectors;

import org.junit.Test;

/**
 * Unit tests for the HTML change log of {@link ReportDiff}.
 */
public class ReportDiffDiffEntriesTest {

    @Test
    public void twoRemovedValuesAreBothShown() throws Exception {
        List<String> details = ReportDiff.buildDiffEntries("{\"subscribers\":[1,2,3]}", "{\"subscribers\":[3]}")
                .stream().map(ReportDiff.DiffEntry::getDetail).collect(Collectors.toList());

        assertEquals(List.of("1 → (removed)", "2 → (removed)"), details);
    }
}
