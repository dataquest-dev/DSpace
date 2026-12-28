/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.external;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import com.fasterxml.jackson.databind.JsonNode;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.impl.client.HttpClientBuilder;
import org.dspace.app.client.DSpaceHttpClientFactory;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;


public class OpenAIRERestConnectorTest {

    private MockWebServer mockServer;
    private MockedStatic<DSpaceHttpClientFactory> mockedFactory;
    private RequestConfig requestConfig;
    private OpenaireRestConnector connector;

    @Before
    public void setUp() throws IOException {
        mockServer = new MockWebServer();
        mockServer.start();
        connector = new OpenaireRestConnector("http://localhost:" + mockServer.getPort());

        // a real client without the DSpace kernel
        DSpaceHttpClientFactory factory = mock(DSpaceHttpClientFactory.class);
        when(factory.buildWithRequestConfig(any())).thenAnswer(invocation -> {
            requestConfig = invocation.getArgument(0);
            return HttpClientBuilder.create().setDefaultRequestConfig(requestConfig).build();
        });
        mockedFactory = mockStatic(DSpaceHttpClientFactory.class);
        mockedFactory.when(DSpaceHttpClientFactory::getInstance).thenReturn(factory);
    }

    @After
    public void tearDown() throws IOException {
        mockedFactory.close();
        mockServer.shutdown();
    }

    @Test
    public void searchProjectByKeywords() throws Exception {
        enqueue("openaire-projects.json");

        JsonNode response = connector.searchProjectByKeywords(1, 10, "robotic", "mushroom");

        assertEquals(153, response.path("header").path("numFound").asInt());
        assertEquals(10, response.path("results").size());
        assertEquals("/graph/v3/projects?search=robotic+mushroom&page=1&pageSize=10",
                mockServer.takeRequest().getPath());
    }

    @Test
    public void searchProjectByIDAndFunder() throws Exception {
        enqueue("openaire-project.json");

        JsonNode response = connector.searchProjectByIDAndFunder("ME+618", "MSM", 1, 1);

        assertEquals("825460", response.path("results").path(0).path("code").textValue());
        assertEquals("/graph/v3/projects?code=%22ME+618%22&fundingShortName=MSM&page=1&pageSize=1",
                mockServer.takeRequest().getPath());
    }

    @Test
    public void errorIsNotAResult() {
        mockServer.enqueue(new MockResponse().setResponseCode(400).setBody("{\"message\":\"Mismatched quotes\"}"));

        assertNull(connector.searchProjectByKeywords(1, 10, "%22"));
    }

    @Test
    public void requestHasTimeouts() throws Exception {
        enqueue("openaire-no-projects.json");

        connector.searchProjectByKeywords(1, 10, "82546");

        assertTrue(requestConfig.getConnectTimeout() > 0);
        assertTrue(requestConfig.getSocketTimeout() > 0);
    }

    private void enqueue(String resource) throws IOException {
        try (InputStream is = getClass().getResourceAsStream(resource)) {
            mockServer.enqueue(new MockResponse().setBody(new String(is.readAllBytes(), StandardCharsets.UTF_8)));
        }
    }
}
