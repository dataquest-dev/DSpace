/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.xoai.tests.unit.util;

import static org.junit.Assert.assertEquals;

import java.time.Instant;

import org.dspace.xoai.util.DateUtils;
import org.junit.Test;

public class DateUtilsTest {

    @Test
    public void testFormatOaiDate() {
        Instant date = Instant.parse("2025-10-09T18:53:58.376565922Z");
        String formatted = DateUtils.format(date);
        assertEquals("2025-10-09T18:53:58Z", formatted);
    }

    @Test
    public void incompleteDateIsItsFirstMoment() {
        assertEquals(Instant.parse("2010-05-03T10:20:30Z"), DateUtils.parse("2010-05-03T10:20:30Z"));
        assertEquals(Instant.parse("2010-05-03T10:20:30Z"), DateUtils.parse("2010-05-03T10:20:30"));
        assertEquals(Instant.parse("2010-05-03T10:20:30Z"), DateUtils.parse("2010-05-03T10:20:30.000"));
        assertEquals(Instant.parse("2010-05-03T10:20:00Z"), DateUtils.parse("2010-05-03T10:20"));
        assertEquals(Instant.parse("2010-05-03T10:00:00Z"), DateUtils.parse("2010-05-03T10"));
        assertEquals(Instant.parse("2010-05-03T00:00:00Z"), DateUtils.parse("2010-05-03"));
        assertEquals(Instant.parse("2010-05-01T00:00:00Z"), DateUtils.parse("2010-05"));
        assertEquals(Instant.parse("2010-01-01T00:00:00Z"), DateUtils.parse("2010"));
    }

    @Test
    public void dayThatDoesNotExistIsTheFirstMomentOfItsMonth() {
        assertEquals(Instant.parse("2010-02-01T00:00:00Z"), DateUtils.parse("2010-02-31"));
        assertEquals(Instant.parse("2010-04-01T00:00:00Z"), DateUtils.parse("2010-04-31T10:20:30"));
        assertEquals(Instant.parse("2010-05-01T00:00:00Z"), DateUtils.parse("2010-05-32"));
    }
}
