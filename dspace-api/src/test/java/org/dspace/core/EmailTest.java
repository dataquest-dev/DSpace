/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.core;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;

import java.io.ByteArrayInputStream;
import java.io.IOException;

import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import org.dspace.AbstractDSpaceTest;
import org.dspace.services.ConfigurationService;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests for email sender.
 *
 * @author mwood
 */
public class EmailTest
        extends AbstractDSpaceTest {
    private ConfigurationService config;

    @Before
    public void init_test() {
        config = kernelImpl.getConfigurationService();
    }

    @Test
    public void testNullParameter()
            throws MessagingException, IOException {
        // Ensure that no mail goes out
        config.setProperty("mail.server.disabled", "true");

        Email email = new Email();
        email.setContent("null test",
                "Testing: parameter value is /${params[0]}/.");
        email.addArgument(null);
        email.build();
        String message = email.getMessage();
        assertThat("Null message parameter should be transformed to empty",
                message, not(containsString("(null)")));
    }

    @Test
    public void testNotNullParameter()
            throws MessagingException, IOException {
        // Ensure that no mail goes out
        config.setProperty("mail.server.disabled", "true");

        Email email = new Email();
        email.setContent("not-null test",
                "Testing: parameter value is /${params[0]}/.");
        String testParam = "axolotl";
        email.addArgument(testParam);
        email.build();
        String message = email.getMessage();
        assertThat("Null message parameter should be transformed to empty",
                message, containsString(testParam));
    }

    @Test
    public void testHtmlBodyWithAttachment()
            throws MessagingException, IOException {
        Email email = new Email();
        email.setContent("html test", "<p>table</p>");
        email.setHtml("table");
        email.addAttachment(new ByteArrayInputStream(new byte[0]), "report.txt", "text/plain");
        email.build();

        Multipart parts = (Multipart) email.message.getContent();
        assertThat(parts.getCount(), is(2));
        Multipart body = (Multipart) parts.getBodyPart(0).getContent();
        assertThat(body.getBodyPart(0).getContent(), is("table"));
        assertThat(body.getBodyPart(1).getContent(), is("<p>table</p>"));
        assertThat(body.getBodyPart(1).getDataHandler().getContentType(), startsWith("text/html"));
    }

    @Test
    public void testHtmlBodyWithoutCharsetIsUtf8()
            throws MessagingException, IOException {
        Email email = new Email();
        email.setContent("charset test", "<p>a → b</p>");
        email.setHtml(null);
        email.build();

        assertThat(email.message.getDataHandler().getContentType(), is("text/html; charset=UTF-8"));
    }

    @Test
    public void testResetClearsHtml()
            throws MessagingException, IOException {
        Email email = new Email();
        email.setContent("reset test", "plain");
        email.setHtml("alternative");
        email.reset();
        email.build();

        assertThat(email.message.getContent(), is("plain"));
    }
}
