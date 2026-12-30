/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import com.sun.net.httpserver.HttpServer;
import org.apache.commons.io.IOUtils;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.impl.client.CloseableHttpClient;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.content.Item;
import org.dspace.importer.external.crossref.CrossRefImportMetadataSourceServiceImpl;
import org.dspace.importer.external.datamodel.ImportRecord;
import org.dspace.importer.external.exception.MetadataSourceException;
import org.dspace.importer.external.liveimportclient.service.LiveImportClientImpl;
import org.dspace.importer.external.metadatamapping.MetadatumDTO;
import org.dspace.services.ConfigurationService;
import org.junit.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Integration tests for {@link CrossRefImportMetadataSourceServiceImpl}
 * 
 * @author Mykhaylo Boychuk (mykhaylo.boychuk at 4science.com)
 */
public class CrossRefImportMetadataSourceServiceIT extends AbstractLiveImportIntegrationTest {

    @Autowired
    private LiveImportClientImpl liveImportClientImpl;

    @Autowired
    private CrossRefImportMetadataSourceServiceImpl crossRefServiceImpl;

    @Autowired
    private ConfigurationService configurationService;

    @Test
    public void crossRefImportMetadataGetNoRecordsTest() throws Exception {
        context.turnOffAuthorisationSystem();
        CloseableHttpClient originalHttpClient = liveImportClientImpl.getHttpClient();
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);
        try {
            liveImportClientImpl.setHttpClient(httpClient);
            CloseableHttpResponse response = mockResponse("" , 404, "Not Found");
            when(httpClient.execute(ArgumentMatchers.any())).thenReturn(response);

            context.restoreAuthSystemState();
            Collection<ImportRecord> recordsImported = crossRefServiceImpl.getRecords("test query", 0, 2);
            assertEquals(0, recordsImported.size());
        } finally {
            liveImportClientImpl.setHttpClient(originalHttpClient);
        }
    }

    @Test
    public void crossRefImportMetadataGetRecordsTest() throws Exception {
        context.turnOffAuthorisationSystem();
        CloseableHttpClient originalHttpClient = liveImportClientImpl.getHttpClient();
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);
        try (InputStream crossRefResp = getClass().getResourceAsStream("crossRef-test.json")) {

            String crossRefRespXmlResp = IOUtils.toString(crossRefResp, Charset.defaultCharset());

            liveImportClientImpl.setHttpClient(httpClient);
            CloseableHttpResponse response = mockResponse(crossRefRespXmlResp, 200, "OK");
            when(httpClient.execute(ArgumentMatchers.any())).thenReturn(response);

            context.restoreAuthSystemState();
            ArrayList<ImportRecord> collection2match = getRecords();
            Collection<ImportRecord> recordsImported = crossRefServiceImpl.getRecords("test query", 0, 2);
            assertEquals(2, recordsImported.size());
            matchRecords(new ArrayList<ImportRecord>(recordsImported), collection2match);
        } finally {
            liveImportClientImpl.setHttpClient(originalHttpClient);
        }
    }

    @Test
    public void crossRefImportMetadataGetRecordsCountTest() throws Exception {
        context.turnOffAuthorisationSystem();
        CloseableHttpClient originalHttpClient = liveImportClientImpl.getHttpClient();
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);
        try (InputStream crossRefResp = getClass().getResourceAsStream("crossRef-test.json")) {
            String crossRefRespXmlResp = IOUtils.toString(crossRefResp, Charset.defaultCharset());

            liveImportClientImpl.setHttpClient(httpClient);
            CloseableHttpResponse response = mockResponse(crossRefRespXmlResp, 200, "OK");
            when(httpClient.execute(ArgumentMatchers.any())).thenReturn(response);

            context.restoreAuthSystemState();
            int tot = crossRefServiceImpl.getRecordsCount("test query");
            assertEquals(10, tot);
        } finally {
            liveImportClientImpl.setHttpClient(originalHttpClient);
        }
    }

    @Test
    public void crossRefImportMetadataGetRecordByIdTest() throws Exception {
        context.turnOffAuthorisationSystem();
        CloseableHttpClient originalHttpClient = liveImportClientImpl.getHttpClient();
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);

        try (InputStream crossRefResp = getClass().getResourceAsStream("crossRef-by-id.json")) {

            String crossRefRespXmlResp = IOUtils.toString(crossRefResp, Charset.defaultCharset());

            liveImportClientImpl.setHttpClient(httpClient);
            CloseableHttpResponse response = mockResponse(crossRefRespXmlResp, 200, "OK");
            when(httpClient.execute(ArgumentMatchers.any())).thenReturn(response);

            context.restoreAuthSystemState();
            ArrayList<ImportRecord> collection2match = getRecords();
            collection2match.remove(1);
            ImportRecord recordImported = crossRefServiceImpl.getRecord("10.26693/jmbs01.02.184");
            assertNotNull(recordImported);
            Collection<ImportRecord> recordsImported = Arrays.asList(recordImported);
            matchRecords(new ArrayList<ImportRecord>(recordsImported), collection2match);
        } finally {
            liveImportClientImpl.setHttpClient(originalHttpClient);
        }
    }

    @Test
    public void crossRefImportMetadataSlowAnswerTest() throws Exception {
        assertSearchFindsRecords(2000, 0);
    }

    @Test
    public void crossRefImportMetadataOneRequestPerSecondTest() throws Exception {
        assertSearchFindsRecords(0, 1000);
    }

    @Test
    public void crossRefImportMetadataShorterLimitForDoiTest() throws Exception {
        HttpServer server = startCrossref(4000, 0);
        try {
            assertEquals(2, crossRefServiceImpl.getRecords("test query", 0, 2).size());
            assertThrows(MetadataSourceException.class, () -> crossRefServiceImpl.getRecord("10.26693/jmbs01.02.184"));
        } finally {
            stopCrossref(server);
        }
    }

    private void assertSearchFindsRecords(long delay, long pause) throws Exception {
        HttpServer server = startCrossref(delay, pause);
        try {
            assertEquals(2, crossRefServiceImpl.getRecords("test query", 0, 2).size());
            assertEquals(10, crossRefServiceImpl.getRecordsCount("test query"));
        } finally {
            stopCrossref(server);
        }
    }

    /**
     * @param delay how long Crossref prepares an answer, in milliseconds
     * @param pause Crossref refuses a request that comes sooner after the previous one, in milliseconds
     */
    private HttpServer startCrossref(long delay, long pause) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        try (InputStream crossRefResp = getClass().getResourceAsStream("crossRef-test.json")) {
            byte[] body = IOUtils.toByteArray(crossRefResp);
            AtomicLong lastRequest = new AtomicLong();
            server.createContext("/works", exchange -> {
                long now = System.currentTimeMillis();
                boolean isTooSoon = now - lastRequest.getAndSet(now) < pause;
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                exchange.sendResponseHeaders(isTooSoon ? 429 : 200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
        }
        server.start();
        crossRefServiceImpl.setUrl("http://localhost:" + server.getAddress().getPort() + "/works");
        return server;
    }

    private void stopCrossref(HttpServer server) {
        crossRefServiceImpl.setUrl(configurationService.getProperty("crossref.url"));
        server.stop(0);
    }

    @Test
    public void crossRefImportMetadataNoAnswerTest() throws Exception {
        CloseableHttpClient originalHttpClient = liveImportClientImpl.getHttpClient();
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);
        try {
            liveImportClientImpl.setHttpClient(httpClient);
            when(httpClient.execute(ArgumentMatchers.any())).thenThrow(new SocketTimeoutException("Read timed out"));
            assertSearchFails();

            CloseableHttpResponse response = mockResponse("", 503, "Service Unavailable");
            Mockito.doReturn(response).when(httpClient).execute(ArgumentMatchers.any());
            assertSearchFails();
        } finally {
            liveImportClientImpl.setHttpClient(originalHttpClient);
        }
    }

    private void assertSearchFails() throws Exception {
        // The records are asked first. When only the count fails, the records that were found must stay.
        assertEquals(0, crossRefServiceImpl.getRecordsCount("test query"));
        assertThrows(MetadataSourceException.class, () -> crossRefServiceImpl.getRecords("test query", 0, 2));
        assertThrows(MetadataSourceException.class, () -> crossRefServiceImpl.getRecord("10.26693/jmbs01.02.184"));
    }

    @Test(expected = UnsupportedOperationException.class)
    public void crossRefImportMetadataFindMatchingRecordsTest() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        org.dspace.content.Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                                              .withName("Collection 1")
                                                              .build();

        Item testItem = ItemBuilder.createItem(context, col1)
                                   .withTitle("test item")
                                   .withIssueDate("2021")
                                   .build();

        context.restoreAuthSystemState();
        crossRefServiceImpl.findMatchingRecords(testItem);
    }

    private ArrayList<ImportRecord> getRecords() {
        ArrayList<ImportRecord> records = new ArrayList<>();
        //define first record
        List<MetadatumDTO> metadatums  = new ArrayList<MetadatumDTO>();
        MetadatumDTO title = createMetadatumDTO("dc", "title", null,
                "State of Awareness of Freshers’ Groups Chortkiv State"
                + " Medical College of Prevention of Iodine Deficiency Diseases");
        MetadatumDTO author = createMetadatumDTO("dc", "contributor", "author", "Senyuk, L.V.");
        // is expected the dc.type to be mapped from journal-article to Article
        MetadatumDTO type = createMetadatumDTO("dc", "type", null, "Article");
        MetadatumDTO date = createMetadatumDTO("dc", "date", "issued", "2016-05-19");
        MetadatumDTO ispartof = createMetadatumDTO("dc", "relation", "ispartof",
                                   "Ukraïnsʹkij žurnal medicini, bìologìï ta sportu");
        MetadatumDTO doi = createMetadatumDTO("dc", "identifier", "doi", "10.26693/jmbs01.02.184");
        MetadatumDTO issn = createMetadatumDTO("dc", "identifier", "issn", "2415-3060");
        MetadatumDTO volume = createMetadatumDTO("oaire", "citation", "volume", "1");
        MetadatumDTO issue = createMetadatumDTO("oaire", "citation", "issue", "2");
        MetadatumDTO publisher = createMetadatumDTO("dc", "publisher", null,
                "Petro Mohyla Black Sea National University");

        metadatums.add(title);
        metadatums.add(author);
        metadatums.add(date);
        metadatums.add(type);
        metadatums.add(ispartof);
        metadatums.add(doi);
        metadatums.add(issn);
        metadatums.add(volume);
        metadatums.add(issue);
        metadatums.add(publisher);

        ImportRecord firstrRecord = new ImportRecord(metadatums);

        //define second record
        List<MetadatumDTO> metadatums2  = new ArrayList<MetadatumDTO>();
        MetadatumDTO title2 = createMetadatumDTO("dc", "title", null,
                "Ischemic Heart Disease and Role of Nurse of Cardiology Department");
        MetadatumDTO author2 = createMetadatumDTO("dc", "contributor", "author", "Kozak, K. І.");
        // is expected the dc.type to be mapped from journal-article to Article
        MetadatumDTO type2 = createMetadatumDTO("dc", "type", null, "Article");
        MetadatumDTO date2 = createMetadatumDTO("dc", "date", "issued", "2016-05-19");
        MetadatumDTO ispartof2 = createMetadatumDTO("dc", "relation", "ispartof",
                                     "Ukraïnsʹkij žurnal medicini, bìologìï ta sportu");
        MetadatumDTO doi2 = createMetadatumDTO("dc", "identifier", "doi", "10.26693/jmbs01.02.105");
        MetadatumDTO issn2 = createMetadatumDTO("dc", "identifier", "issn", "2415-3060");
        MetadatumDTO volume2 = createMetadatumDTO("oaire", "citation", "volume", "1");
        MetadatumDTO issue2 = createMetadatumDTO("oaire", "citation", "issue", "2");
        MetadatumDTO publisher2 = createMetadatumDTO("dc", "publisher", null,
                "Petro Mohyla Black Sea National University");

        metadatums2.add(title2);
        metadatums2.add(author2);
        metadatums2.add(date2);
        metadatums2.add(type2);
        metadatums2.add(ispartof2);
        metadatums2.add(doi2);
        metadatums2.add(issn2);
        metadatums2.add(volume2);
        metadatums2.add(issue2);
        metadatums2.add(publisher2);

        ImportRecord secondRecord = new ImportRecord(metadatums2);
        records.add(firstrRecord);
        records.add(secondRecord);
        return records;
    }

}
