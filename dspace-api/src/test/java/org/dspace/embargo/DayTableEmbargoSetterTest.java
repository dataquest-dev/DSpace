/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.embargo;

import static org.junit.Assert.assertEquals;

import java.time.LocalDate;
import java.time.ZoneOffset;

import org.dspace.AbstractDSpaceTest;
import org.dspace.content.DCDate;
import org.dspace.services.ConfigurationService;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class DayTableEmbargoSetterTest extends AbstractDSpaceTest {

    private final ConfigurationService configurationService
        = DSpaceServicesFactory.getInstance().getConfigurationService();

    @Before
    public void setUp() {
        configurationService.setProperty("embargo.terms.open", "forever");
        configurationService.setProperty("embargo.terms.days", new String[] {"90 days:90", "10 years:3650"});
    }

    @After
    public void tearDown() {
        configurationService.reloadConfig();
    }

    @Test
    public void embargoEndsAfterTheNumberOfDays() throws Exception {
        assertEmbargoEndsAfter(90, "90 days");
        assertEmbargoEndsAfter(3650, "10 years");
    }

    private void assertEmbargoEndsAfter(int days, String terms) throws Exception {
        LocalDate before = LocalDate.now(ZoneOffset.UTC);
        DCDate end = new DayTableEmbargoSetter().parseTerms(null, null, terms);
        LocalDate after = LocalDate.now(ZoneOffset.UTC);

        LocalDate endDate = end.toDate().toLocalDate();
        // the test can run over midnight
        LocalDate expected = endDate.equals(before.plusDays(days)) ? before : after;
        assertEquals(terms, expected.plusDays(days), endDate);
    }
}
