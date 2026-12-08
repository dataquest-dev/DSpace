/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.harvest.ore;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Unit tests for {@link OreResourceRejectedException}: the rejected URL must not carry secrets into the log.
 */
public class OreResourceRejectedExceptionTest {

    @Test
    public void messageLeavesOutTheQueryAndFragment() {
        String presigned = "https://s3.example.org/bucket/f.pdf?X-Amz-Signature=s3cr3t&X-Amz-Credential=key#frag";
        OreResourceRejectedException rejected =
            new OreResourceRejectedException(RejectionReason.HOST_NOT_ALLOWED, presigned, "host s3.example.org");

        assertEquals("https://s3.example.org/bucket/f.pdf?[redacted]", rejected.getLoggableUrl());
        assertFalse(rejected.getMessage(), rejected.getMessage().contains("s3cr3t"));
        assertFalse(rejected.getMessage(), rejected.getMessage().contains("frag"));
        assertTrue(rejected.getMessage(), rejected.getMessage().contains("https://s3.example.org/bucket/f.pdf"));
        // the full value stays available to code, it is only kept out of the message
        assertEquals(presigned, rejected.getUrl());
    }

    @Test
    public void messageLeavesOutCredentials() {
        OreResourceRejectedException rejected = new OreResourceRejectedException(
            RejectionReason.USERINFO_PRESENT, "http://user:s3cr3t@8.8.8.8:8080/x", "credentials in authority");

        assertEquals("http://8.8.8.8:8080/x", rejected.getLoggableUrl());
        assertFalse(rejected.getMessage(), rejected.getMessage().contains("s3cr3t"));
    }

    @Test
    public void unparseableUrlIsStillRedacted() {
        OreResourceRejectedException rejected = new OreResourceRejectedException(
            RejectionReason.MALFORMED_AUTHORITY, "http://user:s3cr3t@8.8.8.8/a b?token=s3cr3t", "unparseable URL");

        assertFalse(rejected.getLoggableUrl(), rejected.getLoggableUrl().contains("s3cr3t"));
        assertFalse(rejected.getMessage(), rejected.getMessage().contains("s3cr3t"));
    }

    @Test
    public void unparseableUrlWithALineBreakIsStillRedacted() {
        OreResourceRejectedException rejected = new OreResourceRejectedException(
            RejectionReason.FETCH_FAILED, "http://8.8.8.8/f?sig=s3cr3t\nnext", "transfer failed");

        assertEquals("http://8.8.8.8/f", rejected.getLoggableUrl());
        assertFalse(rejected.getMessage(), rejected.getMessage().contains("s3cr3t"));
    }

    @Test
    public void pathParametersAreRedacted() {
        OreResourceRejectedException rejected = new OreResourceRejectedException(
            RejectionReason.FETCH_FAILED, "https://8.8.8.8/files/f.pdf;jsessionid=s3cr3t", null);

        assertEquals("https://8.8.8.8/files/f.pdf;[redacted]", rejected.getLoggableUrl());
    }

    @Test
    public void plainUrlIsLoggedAsIs() {
        OreResourceRejectedException rejected = new OreResourceRejectedException(
            RejectionReason.FETCH_FAILED, "http://[2001:db8::1]/files/a%20b.pdf", null);

        assertEquals("http://[2001:db8::1]/files/a%20b.pdf", rejected.getLoggableUrl());
        assertEquals(null, new OreResourceRejectedException(RejectionReason.FETCH_FAILED, null, null)
            .getLoggableUrl());
    }
}
