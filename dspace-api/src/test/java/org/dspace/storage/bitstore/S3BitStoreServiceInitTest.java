/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.storage.bitstore;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import org.dspace.AbstractDSpaceTest;
import org.dspace.content.Bitstream;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.async.AsyncResponseTransformer;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.model.CreateBucketResponse;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.S3Exception;

/**
 * Tests how {@link S3BitStoreService} starts when S3 refuses the check of the bucket, and the keys it uses.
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
        refuseTheCheckWith("AccessDenied");

        s3BitStoreService.init();

        assertTrue(s3BitStoreService.isInitialized());
        verify(s3AsyncClient, never()).createBucket(any(Consumer.class));
    }

    @Test
    public void doesNotStartWithAWrongKey() throws Exception {
        refuseTheCheckWith("InvalidAccessKeyId");

        s3BitStoreService.init();

        assertFalse(s3BitStoreService.isInitialized());
    }

    @Test
    public void createsAMissingBucket() throws Exception {
        NoSuchBucketException missing = NoSuchBucketException.builder().build();
        when(s3AsyncClient.listObjectsV2(any(Consumer.class))).thenReturn(CompletableFuture.failedFuture(missing));
        when(s3AsyncClient.createBucket(any(Consumer.class)))
                .thenReturn(CompletableFuture.completedFuture(CreateBucketResponse.builder().build()));

        s3BitStoreService.init();

        assertTrue(s3BitStoreService.isInitialized());
        verify(s3AsyncClient).createBucket(any(Consumer.class));
    }

    @Test
    public void folderNamedLikeTheFlagIsRead() throws Exception {
        s3BitStoreService.setSubfolder("-Reports");
        assertReadKey("-Reports/123456", "123456");
        s3BitStoreService.setUseRelativePath(true);
        assertReadKey("-Reports/12/34/56/123456", "123456");
        assertReadKey("-Reports/folder/file.pdf", "-Rfolder/file.pdf");
    }

    // The flag of a registered bitstream is only in the database, the object in S3 does not have it
    @Test
    public void registeredBitstreamIsReadWithoutTheFlag() throws Exception {
        assertReadKey("folder/file.pdf", "-Rfolder/file.pdf");
        assertReadKey("-Reports/file.pdf", "-R-Reports/file.pdf");
        s3BitStoreService.setUseRelativePath(true);
        assertReadKey("-Reports/file.pdf", "-R-Reports/file.pdf");
    }

    @Test
    public void registeredBitstreamMigratedToASubfolderIsReadFromWhereItWasSaved() throws Exception {
        s3BitStoreService.setSubfolder("assetstore");
        assertReadKey("assetstore/-Rfolder/file.pdf", "-Rfolder/file.pdf");
    }

    // Without a subfolder the original file of a registered bitstream stays in the bucket
    @Test
    public void registeredBitstreamIsSavedAndRemovedWithTheSameKey() throws Exception {
        assertRemovedKey("-Rfolder/file.pdf");
        s3BitStoreService.setSubfolder("assetstore");
        assertRemovedKey("assetstore/-Rfolder/file.pdf");
        s3BitStoreService.setUseRelativePath(true);
        assertRemovedKey("assetstore/folder/file.pdf");
    }

    private void assertReadKey(String expected, String internalId) throws Exception {
        Bitstream bitstream = bitstream(internalId);
        when(s3AsyncClient.getObject(any(Consumer.class), any(AsyncResponseTransformer.class)))
                .thenReturn(CompletableFuture.completedFuture(null));
        when(s3AsyncClient.headObject(any(Consumer.class))).thenReturn(CompletableFuture.completedFuture(
                HeadObjectResponse.builder().contentLength(1L).lastModified(Instant.EPOCH).build()));
        s3BitStoreService.get(bitstream);
        s3BitStoreService.about(bitstream, List.of());

        ArgumentCaptor<Consumer<GetObjectRequest.Builder>> read = ArgumentCaptor.forClass(Consumer.class);
        verify(s3AsyncClient, atLeastOnce()).getObject(read.capture(), any(AsyncResponseTransformer.class));
        assertEquals(expected, withSlashes(GetObjectRequest.builder().applyMutation(read.getValue()).build().key()));
        ArgumentCaptor<Consumer<HeadObjectRequest.Builder>> check = ArgumentCaptor.forClass(Consumer.class);
        verify(s3AsyncClient, atLeastOnce()).headObject(check.capture());
        assertEquals(expected, withSlashes(HeadObjectRequest.builder().applyMutation(check.getValue()).build().key()));
    }

    private void assertRemovedKey(String expected) throws Exception {
        // put() saves with this key
        assertEquals(expected, withSlashes(s3BitStoreService.getFullKey("-Rfolder/file.pdf")));
        when(s3AsyncClient.deleteObject(any(Consumer.class))).thenReturn(CompletableFuture.completedFuture(null));
        s3BitStoreService.remove(bitstream("-Rfolder/file.pdf"));

        ArgumentCaptor<Consumer<DeleteObjectRequest.Builder>> removed = ArgumentCaptor.forClass(Consumer.class);
        verify(s3AsyncClient, atLeastOnce()).deleteObject(removed.capture());
        assertEquals(expected,
                withSlashes(DeleteObjectRequest.builder().applyMutation(removed.getValue()).build().key()));
    }

    private Bitstream bitstream(String internalId) {
        Bitstream bitstream = mock(Bitstream.class);
        when(bitstream.getInternalId()).thenReturn(internalId);
        return bitstream;
    }

    // The service joins the key with the separator of the operating system
    private String withSlashes(String key) {
        return key.replace(File.separatorChar, '/');
    }

    private void refuseTheCheckWith(String errorCode) {
        S3Exception refused = (S3Exception) S3Exception.builder().statusCode(403)
                .awsErrorDetails(AwsErrorDetails.builder().errorCode(errorCode).build()).build();
        when(s3AsyncClient.listObjectsV2(any(Consumer.class))).thenReturn(CompletableFuture.failedFuture(refused));
    }
}
