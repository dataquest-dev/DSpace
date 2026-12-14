/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.storage.bitstore;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

import org.dspace.AbstractUnitTest;
import org.junit.Test;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.model.S3Exception;

/**
 * Unit tests for the bucket probe of {@link S3BitStoreService}.
 */
public class ClarinS3BitStoreServiceTest extends AbstractUnitTest {

    @Test
    public void bucketExistsWhenListingIsForbidden() {
        assertTrue(storeAnswering(403).doesBucketExist("bucket"));
    }

    @Test
    public void bucketIsAbsentOnNotFound() {
        assertFalse(storeAnswering(404).doesBucketExist("bucket"));
    }

    @Test(expected = CompletionException.class)
    public void otherErrorsAreThrown() {
        storeAnswering(500).doesBucketExist("bucket");
    }

    @SuppressWarnings("unchecked")
    private S3BitStoreService storeAnswering(int statusCode) {
        S3AsyncClient client = mock(S3AsyncClient.class);
        when(client.headBucket(any(Consumer.class))).thenReturn(
                CompletableFuture.failedFuture(S3Exception.builder().statusCode(statusCode).build()));
        return new S3BitStoreService(client);
    }
}
