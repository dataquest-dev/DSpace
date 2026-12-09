/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.authenticate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import javax.servlet.http.HttpServletRequest;

import org.dspace.AbstractUnitTest;
import org.dspace.services.ConfigurationService;
import org.junit.Before;
import org.junit.Test;

/**
 * Unit tests for ShibAuthentication
 */
public class ShibAuthenticationTest extends AbstractUnitTest {

    private ShibAuthentication shibAuthentication;

    @Before
    public void setup() {
        shibAuthentication = new ShibAuthentication();
        shibAuthentication.configurationService = mock(ConfigurationService.class);
    }

    /**
     * HTTP headers are only read on the exact Shibboleth login path; request attributes on every path.
     */
    @Test
    public void testHeadersAreOnlyReadOnTheShibbolethLoginPath() {
        assertEquals("user@example.com", findMailHeader("/server", "/server/api/authn/shibboleth"));
        assertEquals("user@example.com", findMailHeader("", "/api/authn/shibboleth"));
        assertNull(findMailHeader("/server", "/server/api/authn/shibboleth/"));
        assertNull(findMailHeader("/server", "/server/api/authn/%73hibboleth"));
        assertNull(findMailHeader("/server", "/server/api/authn//shibboleth"));
        assertNull(findMailHeader("/server", "/api/authn/shibboleth"));
        assertNull(findMailHeader("/server", "/server/api/authn/login"));

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("SHIB-MAIL")).thenReturn("user@example.com");
        assertEquals("user@example.com", shibAuthentication.findAttribute(request, "SHIB-MAIL"));
    }

    private String findMailHeader(String contextPath, String requestUri) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getContextPath()).thenReturn(contextPath);
        when(request.getRequestURI()).thenReturn(requestUri);
        when(request.getHeader("SHIB-MAIL")).thenReturn("user@example.com");
        return shibAuthentication.findAttribute(request, "SHIB-MAIL");
    }
}
