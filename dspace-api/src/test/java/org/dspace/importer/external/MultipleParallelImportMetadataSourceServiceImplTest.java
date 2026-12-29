/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.importer.external;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.dspace.importer.external.datamodel.ImportRecord;
import org.dspace.importer.external.exception.MetadataSourceException;
import org.dspace.importer.external.service.components.QuerySource;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests a search in more sources at once when one of them does not answer
 */
public class MultipleParallelImportMetadataSourceServiceImplTest {

    private static final String DOI = "10.5555/test";

    private final QuerySource broken = mock(QuerySource.class);
    private final QuerySource working = mock(QuerySource.class);
    private final QuerySource both =
        new MultipleParallelImportMetadataSourceServiceImpl(List.of(broken, working), "doi");

    @Before
    public void setUp() throws Exception {
        MetadataSourceException noAnswer = new MetadataSourceException("Read timed out");
        when(broken.getRecordsCount(DOI)).thenThrow(noAnswer);
        when(broken.getRecords(DOI, 0, 10)).thenThrow(noAnswer);
        when(broken.getRecord(DOI)).thenThrow(noAnswer);
    }

    @Test
    public void testRecordOfTheOtherSourceIsFound() throws Exception {
        ImportRecord record = new ImportRecord(List.of());
        when(working.getRecordsCount(DOI)).thenReturn(1);
        when(working.getRecords(DOI, 0, 10)).thenReturn(List.of(record));
        when(working.getRecord(DOI)).thenReturn(record);

        assertEquals(1, both.getRecordsCount(DOI));
        assertEquals(List.of(record), List.copyOf(both.getRecords(DOI, 0, 10)));
        assertSame(record, both.getRecord(DOI));
    }

    @Test
    public void testFailureIsReportedWhenNothingWasFound() {
        assertThrows(RuntimeException.class, () -> both.getRecordsCount(DOI));
        assertThrows(RuntimeException.class, () -> both.getRecord(DOI));
    }
}
