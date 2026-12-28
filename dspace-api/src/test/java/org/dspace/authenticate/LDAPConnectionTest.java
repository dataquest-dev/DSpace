/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.authenticate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Constructor;
import java.util.List;
import javax.naming.directory.DirContext;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.dspace.AbstractUnitTest;
import org.dspace.services.ConfigurationService;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ldap.AuthenticationException;
import org.springframework.ldap.NoPermissionException;
import org.springframework.ldap.core.ContextMapper;
import org.springframework.ldap.core.ContextSource;
import org.springframework.ldap.core.LdapTemplate;
import org.springframework.ldap.core.support.DefaultTlsDirContextAuthenticationStrategy;
import org.springframework.ldap.query.LdapQuery;
import org.springframework.ldap.query.SearchScope;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Tests how {@link LDAPAuthentication} uses its settings for the connection and the search. No LDAP server is needed.
 */
public class LDAPConnectionTest extends AbstractUnitTest {

    private static final String DN = "uid=jdoe,ou=staff,dc=example,dc=org";

    private final ConfigurationService configurationService =
        DSpaceServicesFactory.getInstance().getConfigurationService();

    @Before
    public void setLdapProperties() {
        configurationService.setProperty("authentication-ldap.provider_url", "ldap://ldap.example.org/");
        configurationService.setProperty("authentication-ldap.id_field", "uid");
        configurationService.setProperty("authentication-ldap.search_context", "ou=staff,dc=example,dc=org");
    }

    @After
    public void resetLdapProperties() {
        for (String name : List.of("provider_url", "id_field", "search_context", "search_scope", "starttls",
                                   "search.anonymous")) {
            configurationService.setProperty("authentication-ldap." + name, null);
        }
    }

    @Test
    public void connectionUsesStartTlsWhenItIsEnabled() throws Exception {
        configurationService.setProperty("authentication-ldap.starttls", true);

        LdapTemplate template = (LdapTemplate) ReflectionTestUtils.getField(createSpeaker(), "ldapTemplate");

        Object strategy = ReflectionTestUtils.getField(template.getContextSource(), "authenticationStrategy");
        assertEquals(DefaultTlsDirContextAuthenticationStrategy.class, strategy.getClass());
    }

    @Test
    public void userIsSearchedInTheConfiguredScope() throws Exception {
        configurationService.setProperty("authentication-ldap.search_scope", "1");
        Object speaker = createSpeaker();
        LdapTemplate template = mock(LdapTemplate.class);
        ReflectionTestUtils.setField(speaker, "ldapTemplate", template);

        ReflectionTestUtils.invokeMethod(speaker, "getDNOfUser", context, "jdoe");

        ArgumentCaptor<LdapQuery> query = ArgumentCaptor.forClass(LdapQuery.class);
        verify(template).search(query.capture(), any(ContextMapper.class));
        assertEquals(SearchScope.ONELEVEL, query.getValue().searchScope());
    }

    @Test
    public void userLogsInWithoutSearchAccountAndAnonymousSearch() throws Exception {
        configurationService.setProperty("authentication-ldap.search.anonymous", false);
        ContextSource server = mock(ContextSource.class);
        lenient().when(server.getReadOnlyContext()).thenThrow(new NoPermissionException(
            new javax.naming.NoPermissionException("anonymous search is not allowed")));
        when(server.getContext(DN, "right")).thenReturn(mock(DirContext.class));
        when(server.getContext(DN, "wrong")).thenThrow(new AuthenticationException());
        Object speaker = createSpeaker();
        ReflectionTestUtils.setField(speaker, "ldapTemplate", new LdapTemplate(server));

        assertTrue("the right password", authenticate(speaker, "right"));
        assertFalse("a wrong password", authenticate(speaker, "wrong"));
        assertFalse("an empty password", authenticate(speaker, ""));
    }

    private boolean authenticate(Object speaker, String password) {
        return ReflectionTestUtils.<Boolean>invokeMethod(speaker, "ldapAuthenticate", DN, password, context);
    }

    private Object createSpeaker() throws Exception {
        Constructor<?> constructor = Class.forName(LDAPAuthentication.class.getName() + "$SpeakerToLDAP")
                                          .getDeclaredConstructor(Logger.class);
        constructor.setAccessible(true);
        return constructor.newInstance(LogManager.getLogger(LDAPConnectionTest.class));
    }
}
