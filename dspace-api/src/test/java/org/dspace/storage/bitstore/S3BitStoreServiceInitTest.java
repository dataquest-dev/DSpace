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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import org.dspace.AbstractDSpaceTest;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.model.CreateBucketResponse;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.S3Exception;

/**
 * Tests how {@link S3BitStoreService} starts when S3 refuses the check of the bucket.
 */
@SuppressWarnings("unchecked")
public class S3BitStoreServiceInitTest extends AbstractDSpaceTest {

    @Mock
    private S3AsyncClient s3AsyncClient;

    private S3BitStoreService s3BitStoreService;

    @Before
    public void setUp() {
        s3BitStoreService = new S3BitStoreService(s3AsyncClient);
        s3BitStoreService.setEnabled(true);
        s3BitStoreService.setBucketName("bucket");
    }

    @Test
    public void startsWithAKeyThatMayNotListTheBucket() throws Exception {
        refuseEverythingWith("AccessDenied");

        s3BitStoreService.init();

        assertTrue(s3BitStoreService.isInitialized());
        verify(s3AsyncClient, never()).createBucket(any(Consumer.class));
    }

    @Test
    public void doesNotStartWithAWrongKey() throws Exception {
        refuseEverythingWith("InvalidAccessKeyId");

        s3BitStoreService.init();

        assertFalse(s3BitStoreService.isInitialized());
    }

    @Test
    public void createsAMissingBucket() throws Exception {
        NoSuchBucketException missing = NoSuchBucketException.builder().build();
        when(s3AsyncClient.headBucket(any(Consumer.class))).thenReturn(CompletableFuture.failedFuture(missing));
        when(s3AsyncClient.listObjectsV2(any(Consumer.class))).thenReturn(CompletableFuture.failedFuture(missing));
        when(s3AsyncClient.createBucket(any(Consumer.class)))
                .thenReturn(CompletableFuture.completedFuture(CreateBucketResponse.builder().build()));

        s3BitStoreService.init();

        assertTrue(s3BitStoreService.isInitialized());
        verify(s3AsyncClient).createBucket(any(Consumer.class));
    }

    private void refuseEverythingWith(String errorCode) {
        S3Exception withoutBody = (S3Exception) S3Exception.builder().statusCode(403).build();
        S3Exception refused = (S3Exception) S3Exception.builder().statusCode(403)
                .awsErrorDetails(AwsErrorDetails.builder().errorCode(errorCode).build()).build();
        // the answer to a HEAD request has no body, so it does not say why
        when(s3AsyncClient.headBucket(any(Consumer.class))).thenReturn(CompletableFuture.failedFuture(withoutBody));
        when(s3AsyncClient.listObjectsV2(any(Consumer.class))).thenReturn(CompletableFuture.failedFuture(refused));
        when(s3AsyncClient.createBucket(any(Consumer.class))).thenReturn(CompletableFuture.failedFuture(refused));
    }
}
