/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.List;
import java.util.Map;

import com.nimbusds.jwt.SignedJWT;
import jakarta.servlet.http.Cookie;
import org.dspace.app.rest.security.jwt.EPersonClaimProvider;
import org.dspace.app.rest.test.AbstractControllerIntegrationTest;
import org.dspace.authenticate.OidcAuthenticationBean;
import org.dspace.authenticate.OrcidAuthenticationBean;
import org.dspace.authenticate.oidc.OidcClient;
import org.dspace.authenticate.oidc.model.OidcTokenResponseDTO;
import org.dspace.builder.EPersonBuilder;
import org.dspace.eperson.EPerson;
import org.dspace.orcid.client.OrcidClient;
import org.dspace.orcid.model.OrcidTokenResponseDTO;
import org.dspace.orcid.service.OrcidTokenService;
import org.dspace.services.ConfigurationService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.orcid.jaxb.model.v3.release.record.Email;
import org.orcid.jaxb.model.v3.release.record.Emails;
import org.orcid.jaxb.model.v3.release.record.Person;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Which email from the OIDC and ORCID provider is used to find the account.
 */
public class LoginEmailIT extends AbstractControllerIntegrationTest {

    private static final String FIRST = "first@example.org";
    private static final String SECOND = "second@example.org";

    @Autowired
    private OidcAuthenticationBean oidcAuthentication;
    @Autowired
    private OrcidAuthenticationBean orcidAuthentication;
    @Autowired
    private OrcidTokenService orcidTokenService;
    @Autowired
    private ConfigurationService configurationService;

    private OidcClient originalOidcClient;
    private OrcidClient originalOrcidClient;
    private final OidcClient oidcClient = mock(OidcClient.class);
    private final OrcidClient orcidClient = mock(OrcidClient.class);

    private EPerson first;
    private EPerson second;

    @Before
    public void setup() {
        originalOidcClient = oidcAuthentication.getOidcClient();
        originalOrcidClient = orcidAuthentication.getOrcidClient();
        oidcAuthentication.setOidcClient(oidcClient);
        orcidAuthentication.setOrcidClient(orcidClient);
        configurationService.setProperty("plugin.sequence.org.dspace.authenticate.AuthenticationMethod",
            List.of("org.dspace.authenticate.OidcAuthentication", "org.dspace.authenticate.OrcidAuthentication"));

        context.turnOffAuthorisationSystem();
        first = EPersonBuilder.createEPerson(context).withEmail(FIRST).withCanLogin(true).build();
        second = EPersonBuilder.createEPerson(context).withEmail(SECOND).withCanLogin(true).build();
        context.restoreAuthSystemState();
    }

    @After
    public void restoreClients() {
        oidcAuthentication.setOidcClient(originalOidcClient);
        orcidAuthentication.setOrcidClient(originalOrcidClient);
        orcidTokenService.deleteAll(context);
    }

    @Test
    public void oidcLoginNeedsVerifiedEmail() throws Exception {
        assertEquals(first.getID().toString(), oidcLogin(Map.of("email", FIRST, "email_verified", true)));
        assertEquals("no login", oidcLogin(Map.of("email", FIRST, "email_verified", false)));
        assertEquals("no login", oidcLogin(Map.of("email", FIRST)));
    }

    @Test
    public void orcidLoginUsesVerifiedEmail() throws Exception {
        assertEquals(second.getID().toString(), orcidLogin(email(FIRST, false, false), email(SECOND, true, false)));
    }

    @Test
    public void oidcLoginNeedsVerifiedEmailWithoutClaimSetting() throws Exception {
        configurationService.setProperty("authentication-oidc.user-info.email-verified", null);
        assertEquals(first.getID().toString(), oidcLogin(Map.of("email", FIRST, "email_verified", true)));
        assertEquals("no login", oidcLogin(Map.of("email", FIRST, "email_verified", false)));
    }

    @Test
    public void orcidLoginNeedsEmail() throws Exception {
        assertEquals("no login", orcidLogin());
    }

    @Test
    public void orcidLoginPrefersPrimaryEmail() throws Exception {
        assertEquals(second.getID().toString(), orcidLogin(email(FIRST, true, false), email(SECOND, true, true)));
    }

    private String oidcLogin(Map<String, Object> userInfo) throws Exception {
        OidcTokenResponseDTO token = new OidcTokenResponseDTO();
        token.setAccessToken("token");
        when(oidcClient.getAccessToken(anyString())).thenReturn(token);
        when(oidcClient.getUserInfo(any())).thenReturn(userInfo);
        return login("/api/authn/oidc");
    }

    private String orcidLogin(Email... emails) throws Exception {
        OrcidTokenResponseDTO token = new OrcidTokenResponseDTO();
        token.setAccessToken("token");
        token.setOrcid("0000-1111-2222-3333");
        token.setScope("scope");
        Person person = new Person();
        person.setEmails(new Emails());
        person.getEmails().getEmails().addAll(List.of(emails));
        when(orcidClient.getAccessToken(anyString())).thenReturn(token);
        when(orcidClient.getPerson(any(), any())).thenReturn(person);
        return login("/api/authn/orcid");
    }

    /**
     * Return the id of the account that is logged in.
     */
    private String login(String path) throws Exception {
        Cookie cookie = getClient().perform(get(path).param("code", "123456"))
            .andReturn().getResponse().getCookie("Authorization-cookie");
        return cookie == null ? "no login"
            : SignedJWT.parse(cookie.getValue()).getJWTClaimsSet().getStringClaim(EPersonClaimProvider.EPERSON_ID);
    }

    private Email email(String address, boolean verified, boolean primary) {
        Email email = new Email();
        email.setEmail(address);
        email.setVerified(verified);
        email.setPrimary(primary);
        return email;
    }
}
