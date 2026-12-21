/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.scripts;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;

import jakarta.mail.BodyPart;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.Provider;
import jakarta.mail.Session;
import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.app.launcher.ScriptLauncher;
import org.dspace.app.requestitem.JavaMailTestTransport;
import org.dspace.app.scripts.handler.impl.TestDSpaceRunnableHandler;
import org.dspace.content.ReportResult;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.ReportResultService;
import org.dspace.services.ConfigurationService;
import org.dspace.services.email.EmailServiceImpl;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The mail sent by the report-diff script.
 */
public class ReportDiffEmailIT extends AbstractIntegrationTestWithDatabase {

    private static final String REPORT = "{\"checks\":[{\"name\":\"General Information\",\"report\":{"
            + "\"directoryStats\":[{\"size_bytes\":%d}],\"note\":\"%s\"}}]}";

    private final ReportResultService reportResultService =
            ContentServiceFactory.getInstance().getReportResultService();
    private final ConfigurationService configurationService =
            DSpaceServicesFactory.getInstance().getConfigurationService();

    @Before
    public void useTestTransport() throws Exception {
        Session session = DSpaceServicesFactory.getInstance().getEmailService().getSession();
        Provider provider = new Provider(Provider.Type.TRANSPORT, "dummy",
                JavaMailTestTransport.class.getCanonicalName(), "DSpace", "1.0");
        session.addProvider(provider);
        session.setProvider(provider);
        session.setProtocolForAddress("rfc822", "dummy");
        configurationService.setProperty("mail.server.disabled", "false");
        configurationService.setProperty("mail.message.headers", new String[] {"subject", "charset"});

        context.turnOffAuthorisationSystem();
        createReport(1024, "old <b>");
        createReport(4096, "new");
        context.restoreAuthSystemState();
    }

    @After
    public void restoreMailTransport() {
        ((EmailServiceImpl) DSpaceServicesFactory.getInstance().getEmailService()).reset();
    }

    private void createReport(int size, String note) throws Exception {
        ReportResult report = reportResultService.create(context);
        report.setType("healthcheck");
        report.setValue(String.format(REPORT, size, note));
        reportResultService.update(context, report);
        context.commit();
    }

    private Message sendDiff() throws Exception {
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();
        ScriptLauncher.handleScript(new String[] {"report-diff", "-e", "admin@example.org"},
                ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl);
        assertThat(handler.getErrorMessages(), empty());
        return JavaMailTestTransport.getMessage();
    }

    @Test
    public void mailHasHtmlTableAndPlainText() throws Exception {
        Message message = sendDiff();

        assertThat(message.getSubject(), containsString("Repository health report diff"));
        assertThat(message.getContent(), instanceOf(Multipart.class));
        Multipart parts = (Multipart) message.getContent();
        assertThat(parts.getContentType(), startsWith("multipart/alternative"));
        assertThat((String) parts.getBodyPart(0).getContent(), containsString("Key Changes Between Reports"));

        BodyPart html = parts.getBodyPart(1);
        assertThat(html.getDataHandler().getContentType(), startsWith("text/html"));
        String body = (String) html.getContent();
        assertThat(body, containsString("Assetstore Size</td>"));
        assertThat(body, containsString("old &lt;b&gt;"));
        assertThat(body, not(containsString("$m.")));
        assertThat(body, not(containsString("====")));
    }

    @Test
    public void mailIsPlainTextWhenConfigured() throws Exception {
        configurationService.setProperty("reportdiff.email.html", false);

        assertThat(sendDiff().getContent(), instanceOf(String.class));
    }
}
