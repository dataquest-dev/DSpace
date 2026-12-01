/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.repository;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.when;

import org.dspace.app.rest.ClarinDiscoJuiceFeedsUpdateScheduler;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Unit test for the ClarinDiscoJuiceFeedsController.
 */
@RunWith(MockitoJUnitRunner.class)
public class ClarinDiscoJuiceFeedsControllerTest {

    @Mock
    private ClarinDiscoJuiceFeedsUpdateScheduler clarinDiscoJuiceFeedsUpdateScheduler;

    @InjectMocks
    private ClarinDiscoJuiceFeedsController controller;

    @Test
    public void emptyFeedsReturnEmptyListWithCallback() {
        when(clarinDiscoJuiceFeedsUpdateScheduler.getFeedsContent()).thenReturn(null);

        ResponseEntity response = controller.getDiscojuiceFeeds("dj_md_1");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("dj_md_1([])", response.getBody());
    }
}
