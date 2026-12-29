/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.packager;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.builder.EPersonBuilder;
import org.dspace.content.Site;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.eperson.EPerson;
import org.dspace.eperson.factory.EPersonServiceFactory;
import org.dspace.eperson.service.EPersonService;
import org.junit.Before;
import org.junit.Test;

/**
 * Back up the accounts and restore them over the existing ones.
 */
public class RoleIngesterIT extends AbstractIntegrationTestWithDatabase {

    private static final String EMAIL = "backup@example.org";

    private final EPersonService ePersonService = EPersonServiceFactory.getInstance().getEPersonService();

    private EPerson user;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        context.turnOffAuthorisationSystem();
        user = EPersonBuilder.createEPerson(context).withEmail(EMAIL).build();
        user.setWelcomeInfo("Welcome <all> & more");
        user.setCanEditSubmissionMetadata(true);
        ePersonService.update(context, user);
        context.restoreAuthSystemState();
    }

    @Test
    public void welcomeInfoAndEditPermissionAreRestored() throws Exception {
        String backup = backup();
        setFields("Changed", false);

        restore(backup);

        assertEquals("Welcome <all> & more", user.getWelcomeInfo());
        assertEquals(true, user.getCanEditSubmissionMetadata());
    }

    @Test
    public void falseIsRestoredAsFalse() throws Exception {
        setFields(null, false);
        String backup = backup();
        setFields("Changed", true);

        restore(backup);

        assertNull(user.getWelcomeInfo());
        assertEquals(false, user.getCanEditSubmissionMetadata());
    }

    @Test
    public void missingValuesAreRestoredAsMissing() throws Exception {
        setFields(null, null);
        String backup = backup();
        setFields("Changed", true);

        restore(backup);

        assertNull(user.getWelcomeInfo());
        assertNull(user.getCanEditSubmissionMetadata());
    }

    @Test
    public void oldBackupWithoutTheValuesKeepsTheFields() throws Exception {
        String backup = backup()
            .replaceAll("<welcomeInfo>[^<]*</welcomeInfo>", "<welcomeInfo></welcomeInfo>")
            .replaceAll("<canEditSubmissionMetadata>[^<]*</canEditSubmissionMetadata>",
                "<canEditSubmissionMetadata></canEditSubmissionMetadata>");

        restore(backup);

        assertEquals("Welcome <all> & more", user.getWelcomeInfo());
        assertEquals(true, user.getCanEditSubmissionMetadata());
    }

    private void setFields(String welcomeInfo, Boolean canEdit) throws Exception {
        context.turnOffAuthorisationSystem();
        user.setWelcomeInfo(welcomeInfo);
        user.setCanEditSubmissionMetadata(canEdit);
        ePersonService.update(context, user);
        context.restoreAuthSystemState();
    }

    private String backup() throws Exception {
        Site site = ContentServiceFactory.getInstance().getSiteService().findSite(context);
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        new RoleDisseminator().writeToStream(context, site, stream, false);
        String backup = stream.toString(UTF_8);
        assertTrue(backup, backup.contains(EMAIL));
        // only the accounts, the groups are not a part of these tests
        return backup.replaceAll("(?s)<Groups>.*</Groups>", "");
    }

    private void restore(String backup) throws Exception {
        PackageParameters params = new PackageParameters();
        params.setReplaceModeEnabled(true);
        context.turnOffAuthorisationSystem();
        context.setCurrentUser(admin);
        new RoleIngester().ingestStream(context, null, params, new ByteArrayInputStream(backup.getBytes(UTF_8)));
        context.restoreAuthSystemState();
        user = ePersonService.findByEmail(context, EMAIL);
    }
}
