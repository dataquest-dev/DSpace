/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.external.provider.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dspace.AbstractDSpaceTest;
import org.dspace.content.dto.MetadataValueDTO;
import org.dspace.external.OpenaireRestConnector;
import org.dspace.external.factory.ExternalServiceFactory;
import org.dspace.external.model.ExternalDataObject;
import org.dspace.external.provider.ExternalDataProvider;
import org.dspace.external.service.ExternalDataService;
import org.junit.Before;
import org.junit.Test;

/**
 * Unit tests for OpenaireFundingDataProvider
 * 
 * @author pgraca
 *
 */
public class OpenaireFundingDataProviderTest extends AbstractDSpaceTest {

    ExternalDataService externalDataService;
    ExternalDataProvider openaireFundingDataProvider;
    List<String> calls = new ArrayList<>();

    /**
     * This method will be run before every test as per @Before. It will initialize
     * resources required for each individual unit test.
     *
     * Other methods can be annotated with @Before here or in subclasses but no
     * execution order is guaranteed
     */
    @Before
    public void init() {
        // Set up External Service Factory and set data providers
        externalDataService = ExternalServiceFactory.getInstance().getExternalDataService();
        openaireFundingDataProvider = externalDataService.getExternalDataProvider("openaireFunding");
    }

    @Test
    public void testNumberOfResultsWSingleKeyword() {
        assertNotNull("openaireFundingDataProvider is not null", openaireFundingDataProvider);
        assertEquals("openaireFunding.numberOfResults.query:mock", 153,
                openaireFundingDataProvider.getNumberOfResults("mock"));
    }

    @Test
    public void testNumberOfResultsWKeywords() {
        assertNotNull("openaireFundingDataProvider is not null", openaireFundingDataProvider);
        assertEquals("openaireFunding.numberOfResults.query:mock+test", 153,
                openaireFundingDataProvider.getNumberOfResults("mock+test"));
    }

    @Test
    public void testQueryResultsWSingleKeyword() {
        assertNotNull("openaireFundingDataProvider is not null", openaireFundingDataProvider);
        List<ExternalDataObject> results = openaireFundingDataProvider.searchExternalDataObjects("mock", 0, 10);
        assertEquals("openaireFunding.searchExternalDataObjects.size", 10, results.size());
    }

    @Test
    public void testQueryResultsWKeywords() {
        String value = "Protection of wheat against mushroom disease research.";

        assertNotNull("openaireFundingDataProvider is not null", openaireFundingDataProvider);
        List<ExternalDataObject> results = openaireFundingDataProvider.searchExternalDataObjects("mock+test", 0, 10);
        assertEquals("openaireFunding.searchExternalDataObjects.size", 10, results.size());
        assertTrue("openaireFunding.searchExternalDataObjects.first.value", value.equals(results.get(0).getValue()));
        // info:eu-repo/grantAgreement/MSM/ME/ME+618/CZ
        assertEquals("aW5mbzpldS1yZXBvL2dyYW50QWdyZWVtZW50L01TTS9NRS9NRSs2MTgvQ1o=", results.get(0).getId());
    }

    @Test
    public void testGetDataObject() {
        // info:eu-repo/grantAgreement/EC/RIA/825460/EU
        String id = "aW5mbzpldS1yZXBvL2dyYW50QWdyZWVtZW50L0VDL1JJQS84MjU0NjAvRVU=";
        String value = "European Live Translator";

        assertNotNull("openaireFundingDataProvider is not null", openaireFundingDataProvider);

        Optional<ExternalDataObject> result = openaireFundingDataProvider.getExternalDataObject(id);

        assertTrue("openaireFunding.getExternalDataObject.exists", result.isPresent());
        assertTrue("openaireFunding.getExternalDataObject.value", value.equals(result.get().getValue()));
        assertEquals(id, result.get().getId());
        assertMetadata(result.get(), "oaire", "awardNumber", null, "825460");
        assertMetadata(result.get(), "oaire", "fundingStream", null, "Research and Innovation action");
        assertMetadata(result.get(), "project", "funder", "name", "European Commission");
        assertMetadata(result.get(), "project", "funder", "identifier", "urn:openaire:ec__________::EC");
        assertMetadata(result.get(), "dc", "coverage", "spatial", "EU");
        assertMetadata(result.get(), "dc", "title", "alternative", "ELITR");
        assertTrue("A field missing in the response is not stored", result.get().getMetadata().stream()
                .noneMatch(m -> m.getValue() == null));
    }

    @Test
    public void testGetDataObjectWInvalidId() {
        String id = "WRONGID";

        assertNotNull("openaireFundingDataProvider is not null", openaireFundingDataProvider);

        Optional<ExternalDataObject> result = openaireFundingDataProvider.getExternalDataObject(id);

        assertTrue("openaireFunding.getExternalDataObject.notExists:WRONGID", result.isEmpty());
    }

    @Test
    public void testGetNumberOfResultsWhenResponseIsNull() {
        // Create a mock connector that returns null
        OpenaireFundingDataProvider provider = new OpenaireFundingDataProvider();
        provider.setSourceIdentifier("test");
        provider.setConnector(new OpenaireRestConnector("test") {
            @Override
            public JsonNode searchProjectByKeywords(int page, int size, String... keywords) {
                return null;
            }
        });

        // Should return 0 when response is null, not throw NullPointerException
        int result = provider.getNumberOfResults("test");
        assertEquals("Should return 0 when response is null", 0, result);
    }

    @Test
    public void testGetDataObjectWhenResponseIsNull() throws Exception {
        assertTrue(provider(null).getExternalDataObject(encode("info:eu-repo/grantAgreement/EC/RIA/825460/EU"))
                .isEmpty());
        assertEquals(List.of("1/100 EC 825460"), calls);
    }

    @Test
    public void testGetDataObjectIsTheRequestedProject() throws Exception {
        OpenaireFundingDataProvider provider = provider("{'results': ["
                + "{'code': '1', 'title': 'Other', 'funding': {'funder': {'shortname': 'EC'}}},"
                + "{'code': '1', 'title': 'Requested', 'funding': null}]}");

        assertEquals("Requested", provider.getExternalDataObject(encode("info:eu-repo/grantAgreement/+/+/1/+"))
                .get().getValue());
        assertTrue(provider.getExternalDataObject(encode("info:eu-repo/grantAgreement/FCT/+/1/PT")).isEmpty());
    }

    @Test
    public void testIdHasTheDeepestFundingLevel() throws Exception {
        OpenaireFundingDataProvider provider = provider("{'results': [{'code': '313082', 'title': 'RISIS', 'funding':"
                + "{'funder': {'shortname': 'EC', 'jurisdiction': {'code': 'EU'}}, 'level0': {'name': 'FP7'},"
                + "'level1': {'name': 'SP4'}, 'level2': {'name': 'INFRA', 'description': 'INFRASTRUCTURES'}}}]}");

        ExternalDataObject project = provider.searchExternalDataObjects("RISIS", 0, 10).get(0);

        assertEquals(encode("info:eu-repo/grantAgreement/EC/INFRA/313082/EU"), project.getId());
        assertMetadata(project, "oaire", "fundingStream", null, "INFRASTRUCTURES");
    }

    @Test
    public void testProjectWithoutTitleHasAName() throws Exception {
        OpenaireFundingDataProvider provider = provider("{'results': ["
                + "{'code': 'ANR-25-CFFS-0056', 'title': null, 'acronym': 'EMBRACE'},"
                + "{'code': '3/2002/396', 'title': null, 'acronym': null}]}");

        List<ExternalDataObject> projects = provider.searchExternalDataObjects("EMBRACE", 0, 10);

        assertEquals("EMBRACE", projects.get(0).getValue());
        assertEquals("EMBRACE", projects.get(0).getDisplayValue());
        assertMetadata(projects.get(0), "dc", "title", null, "EMBRACE");
        assertMetadata(projects.get(1), "dc", "title", null, "3/2002/396");
    }

    @Test
    public void testQueryIsPlainText() throws Exception {
        OpenaireFundingDataProvider provider = provider(null);

        provider.searchExternalDataObjects("EH22_008/0004595", 0, 10);
        provider.searchExternalDataObjects("\"Live Translator (ELITR AND", 10, 10);
        provider.getNumberOfResults("\"Live Translator (ELITR AND");

        String text = "Live+Translator+%22%28ELITR%22+%22AND%22";
        assertEquals(List.of("1/10 EH22_008%2F0004595", "2/10 " + text, "1/1 " + text), calls);
    }

    @Test
    public void testQueryKeepsBracketsAndOperatorWords() throws Exception {
        OpenaireFundingDataProvider provider = provider(null);

        provider.searchExternalDataObjects("Plate-form(E)3", 0, 10);
        provider.searchExternalDataObjects("NOT-FOR-PROFIT", 0, 10);
        provider.searchExternalDataObjects("TOOLS AND METHODS", 0, 10);

        assertEquals(List.of("1/10 %22Plate-form%28E%293%22", "1/10 NOT-FOR-PROFIT", "1/10 TOOLS+%22AND%22+METHODS"),
                calls);
    }

    @Test
    public void testNothingToSearch() throws Exception {
        OpenaireFundingDataProvider provider = provider(null);

        assertTrue(provider.searchExternalDataObjects("\" \"", 0, 10).isEmpty());
        assertEquals(0, provider.getNumberOfResults("   "));
        assertTrue("Openaire answers an empty query with all its projects", calls.isEmpty());
    }

    @Test(expected = IllegalArgumentException.class)
    public void testPageLargerThanOpenaireAllows() throws Exception {
        provider(null).searchExternalDataObjects("mock", 0, 101);
    }

    /**
     * A provider whose connector notes the calls and always gives the same answer.
     */
    private OpenaireFundingDataProvider provider(String json) throws Exception {
        JsonNode answer = json == null ? null : new ObjectMapper().readTree(json.replace('\'', '"'));
        OpenaireFundingDataProvider provider = new OpenaireFundingDataProvider();
        provider.setSourceIdentifier("test");
        provider.setMetadataFields(((OpenaireFundingDataProvider) openaireFundingDataProvider).getMetadataFields());
        provider.setConnector(new OpenaireRestConnector("test") {
            @Override
            public JsonNode searchProjectByKeywords(int page, int size, String... keywords) {
                calls.add(page + "/" + size + " " + String.join("+", keywords));
                return answer;
            }

            @Override
            public JsonNode searchProjectByIDAndFunder(String projectID, String projectFunder, int page, int size) {
                calls.add(page + "/" + size + " " + projectFunder + " " + projectID);
                return answer;
            }
        });
        return provider;
    }

    private static String encode(String uri) {
        return Base64.getEncoder().encodeToString(uri.getBytes(StandardCharsets.UTF_8));
    }

    private void assertMetadata(ExternalDataObject object, String schema, String element, String qualifier,
                                String value) {
        assertEquals(List.of(value), object.getMetadata().stream()
                .filter(m -> schema.equals(m.getSchema()) && element.equals(m.getElement())
                        && Objects.equals(qualifier, m.getQualifier()))
                .map(MetadataValueDTO::getValue).toList());
    }
}
