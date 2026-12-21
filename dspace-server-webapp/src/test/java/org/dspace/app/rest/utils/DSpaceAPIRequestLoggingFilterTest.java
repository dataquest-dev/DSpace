/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.utils;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.dspace.services.ConfigurationService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The line {@link DSpaceAPIRequestLoggingFilter} writes for a request has no request-a-copy or download token.
 */
public class DSpaceAPIRequestLoggingFilterTest {

    private static final String TOKEN = "0a1b2c3d4e5f60718293a4b5c6d7e8f9";

    private final List<String> lines = new ArrayList<>();
    private final Logger logger = (Logger) LogManager.getLogger(DSpaceAPIRequestLoggingFilter.class);
    private final AbstractAppender appender = new AbstractAppender("lines", null, null, true, Property.EMPTY_ARRAY) {
        @Override
        public void append(LogEvent event) {
            lines.add(event.getMessage().getFormattedMessage());
        }
    };
    private DSpaceAPIRequestLoggingFilter filter;

    @Before
    public void setUp() {
        ConfigurationService configurationService = mock(ConfigurationService.class);
        when(configurationService.getBooleanProperty(eq("logging.server.include-query-string"), eq(false)))
                .thenReturn(true);
        when(configurationService.getIntProperty(eq("logging.server.max-payload-length"), anyInt())).thenReturn(100);
        filter = new DSpaceAPIRequestLoggingFilter();
        ReflectionTestUtils.setField(filter, "configurationService", configurationService);
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.INFO);
    }

    @After
    public void tearDown() {
        logger.removeAppender(appender);
        appender.stop();
    }

    private String lineOf(String uri, String query, String referrer) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setQueryString(query);
        request.addHeader("X-Referrer", referrer);
        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
        assertEquals(1, lines.size());
        return lines.remove(0);
    }

    @Test
    public void tokensAreHidden() throws Exception {
        String line = lineOf("/server/api/tools/itemrequests/" + TOKEN, null, "/request-a-copy/" + TOKEN);
        assertThat(line, not(containsString(TOKEN)));
        assertThat(line, containsString("/server/api/tools/itemrequests/***] originated from /request-a-copy/***"));

        line = lineOf("/server/api/core/bitstreams/1/content", "dtoken=" + TOKEN + "&accessToken=" + TOKEN,
                "/login?redirect=%2Fbitstreams%2F1%2Fdownload%3FaccessToken%3D" + TOKEN);
        assertThat(line, not(containsString(TOKEN)));
        assertThat(line, containsString("content?dtoken=***&accessToken=***]"));

        for (String page : List.of("register", "forgot", "external-login", "review-account")) {
            line = lineOf("/server/api", null, "/" + page + "/" + TOKEN);
            assertThat(line, containsString("originated from /" + page + "/***"));
        }
    }

    @Test
    public void otherRequestsAreLoggedAsTheyAre() throws Exception {
        String line = lineOf("/server/api/core/items/1", "embed=thumbnail", "/items/1/request-a-copy?bitstream=2");
        assertThat(line, containsString("GET /server/api/core/items/1?embed=thumbnail] originated from "
                + "/items/1/request-a-copy?bitstream=2"));
    }
}
