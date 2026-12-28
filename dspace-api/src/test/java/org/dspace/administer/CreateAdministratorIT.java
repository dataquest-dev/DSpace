/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.administer;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.Console;
import java.io.PrintStream;
import java.util.List;
import java.util.stream.Collectors;

import org.apache.commons.cli.CommandLine;
import org.apache.commons.cli.DefaultParser;
import org.apache.commons.cli.Options;
import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.builder.EPersonBuilder;
import org.dspace.content.clarin.ClarinUserRegistration;
import org.dspace.content.factory.ClarinServiceFactory;
import org.dspace.content.service.clarin.ClarinUserRegistrationService;
import org.dspace.eperson.EPerson;
import org.dspace.eperson.Group;
import org.dspace.eperson.factory.EPersonServiceFactory;
import org.dspace.eperson.service.EPersonService;
import org.dspace.eperson.service.GroupService;
import org.junit.After;
import org.junit.Test;

/**
 * Runs the create-administrator command and checks the CLARIN user registration it creates.
 */
public class CreateAdministratorIT extends AbstractIntegrationTestWithDatabase {

    private static final String EMAIL = "create-administrator-it@example.com";

    private final EPersonService ePersonService = EPersonServiceFactory.getInstance().getEPersonService();
    private final GroupService groupService = EPersonServiceFactory.getInstance().getGroupService();
    private final ClarinUserRegistrationService clarinUserRegistrationService =
            ClarinServiceFactory.getInstance().getClarinUserRegistration();

    /**
     * Removes the administrator the command created, the command commits with its own context.
     */
    @After
    public void deleteCreatedAdministrator() throws Exception {
        EPerson created = ePersonService.findByEmail(context, EMAIL);
        if (created != null) {
            EPersonBuilder.deleteEPerson(created.getID());
        }
    }

    /**
     * -o ends up in user_registration.organization of the new administrator.
     */
    @Test
    public void organizationOptionIsStoredInUserRegistration() throws Exception {
        CreateAdministrator.main(new String[] {"-e", EMAIL, "-f", "First", "-l", "Last", "-c", "en",
            "-p", password, "-o", "MyOrg"});

        context.turnOffAuthorisationSystem();
        EPerson created = ePersonService.findByEmail(context, EMAIL);
        assertNotNull(created);
        assertTrue(groupService.isMember(context, created, Group.ADMIN));

        List<ClarinUserRegistration> registrations =
                clarinUserRegistrationService.findByEPersonUUID(context, created.getID());
        assertEquals(1, registrations.size());
        assertEquals("MyOrg", registrations.get(0).getOrganization());
        assertEquals(EMAIL, registrations.get(0).getEmail());
        assertTrue(registrations.get(0).isConfirmation());
    }

    /**
     * Without -o the registration gets the unknown organization, and -c still sets the language.
     */
    @Test
    public void missingOrganizationOptionFallsBackToUnknown() throws Exception {
        CreateAdministrator.main(new String[] {"-e", EMAIL, "-f", "First", "-l", "Last", "-c", "cs",
            "-p", password});

        context.turnOffAuthorisationSystem();
        EPerson created = ePersonService.findByEmail(context, EMAIL);
        assertEquals("cs", created.getLanguage());
        List<ClarinUserRegistration> registrations =
                clarinUserRegistrationService.findByEPersonUUID(context, created.getID());
        assertEquals(1, registrations.size());
        assertEquals(ClarinUserRegistration.UNKNOWN_USER_REGISTRATION, registrations.get(0).getOrganization());
    }

    @Test
    public void secondRunDoesNotAddAnotherUserRegistration() throws Exception {
        CreateAdministrator.main(new String[] {"-e", EMAIL, "-f", "First", "-l", "Last", "-c", "en",
            "-p", password, "-o", "MyOrg"});
        CreateAdministrator.main(new String[] {"-e", EMAIL, "-f", "First", "-l", "Last", "-c", "en",
            "-p", password, "-o", "OtherOrg"});

        assertEquals(List.of("MyOrg"), getOrganizations());
    }

    @Test
    public void existingUserKeepsNameAndLanguageWithoutTerminal() throws Exception {
        createExistingUser();

        CreateAdministrator.main(new String[] {"-e", EMAIL, "-f", "Admin", "-l", "User", "-c", "en",
            "-p", "newPassword"});

        assertUser("Jana Test", "cs", "newPassword", true);
        assertEquals(1, getOrganizations().size());
    }

    @Test
    public void existingUserKeepsPasswordWithoutTerminalAndWithoutPasswordOption() throws Exception {
        createExistingUser();

        CreateAdministrator.main(new String[] {"-e", EMAIL, "-f", "Admin", "-l", "User", "-c", "en"});

        assertUser("Jana Test", "cs", "oldPassword", true);
    }

    @Test
    public void existingUserIsNotChangedWhenNotConfirmed() throws Exception {
        createExistingUser();

        runInTerminal("n", "-e", EMAIL, "-f", "Admin", "-l", "User", "-c", "de");

        assertUser("Jana Test", "cs", "oldPassword", false);
        assertEquals(0, getOrganizations().size());
    }

    @Test
    public void existingUserIsChangedWhenConfirmed() throws Exception {
        createExistingUser();

        runInTerminal("y", "-e", EMAIL, "-f", "Admin", "-l", "User", "-c", "en");

        assertUser("Admin User", "en", "oldPassword", true);
        assertEquals(1, getOrganizations().size());
    }

    @Test
    public void questionSaysThatExistingUserHasNoPassword() throws Exception {
        context.turnOffAuthorisationSystem();
        EPersonBuilder.createEPerson(context).withEmail(EMAIL).withNameInMetadata("Jana", "Test").build();
        context.commit();
        context.restoreAuthSystemState();

        PrintStream terminal = System.out;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        System.setOut(new PrintStream(output));
        try {
            runInTerminal("n", "-e", EMAIL, "-f", "Admin", "-l", "User", "-c", "en");
        } finally {
            System.setOut(terminal);
        }

        assertThat(output.toString(), containsString("password: none"));
    }

    @Test
    public void languageOptionIsUsedWithoutPasswordOption() throws Exception {
        runInTerminal("", "-e", EMAIL, "-f", "Admin", "-l", "User", "-c", "de");

        assertUser("Admin User", "de", "typedPassword", true);
    }

    private void createExistingUser() throws Exception {
        context.turnOffAuthorisationSystem();
        EPersonBuilder.createEPerson(context)
            .withEmail(EMAIL)
            .withNameInMetadata("Jana", "Test")
            .withLanguage("cs")
            .withPassword("oldPassword")
            .build();
        context.commit();
        context.restoreAuthSystemState();
    }

    /**
     * Runs the command as in a terminal. The user types the answer, and typedPassword when asked for a password.
     */
    private void runInTerminal(String answer, String... args) throws Exception {
        Console console = mock(Console.class);
        when(console.readLine()).thenReturn(answer);
        when(console.readPassword()).thenAnswer(call -> "typedPassword".toCharArray());
        Options options = new Options().addOption("e", true, "").addOption("f", true, "").addOption("l", true, "")
            .addOption("c", true, "").addOption("p", true, "").addOption("o", true, "");
        CommandLine line = new DefaultParser().parse(options, args);
        CreateAdministrator command = new CreateAdministrator();
        command.console = console;
        command.negotiateAdministratorDetails(line);
    }

    private void assertUser(String name, String language, String password, boolean isAdmin) throws Exception {
        context.turnOffAuthorisationSystem();
        EPerson user = ePersonService.findByEmail(context, EMAIL);
        assertEquals(name, user.getFullName());
        assertEquals(language, user.getLanguage());
        assertTrue("the password should be " + password, ePersonService.checkPassword(context, user, password));
        assertEquals("member of " + Group.ADMIN, isAdmin, groupService.isMember(context, user, Group.ADMIN));
    }

    private List<String> getOrganizations() throws Exception {
        context.turnOffAuthorisationSystem();
        EPerson user = ePersonService.findByEmail(context, EMAIL);
        return clarinUserRegistrationService.findByEPersonUUID(context, user.getID()).stream()
            .map(ClarinUserRegistration::getOrganization).collect(Collectors.toList());
    }
}
