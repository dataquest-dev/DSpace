/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.harvest;

import static org.junit.Assert.assertEquals;

import java.util.List;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.content.Item;
import org.dspace.content.MetadataValue;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.ItemService;
import org.dspace.handle.Handle;
import org.dspace.harvest.HarvestedCollection;
import org.dspace.harvest.factory.HarvestServiceFactory;
import org.dspace.harvest.service.HarvestedCollectionService;
import org.dspace.harvest.service.HarvestedItemService;
import org.dspace.services.ConfigurationService;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Integration tests for the harvest command line script.
 */
public class HarvestCliIT extends AbstractIntegrationTestWithDatabase {

    private static final String OAI_ROOT = "<OAI-PMH xmlns=\"http://www.openarchives.org/OAI/2.0/\" "
        + "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xsi:schemaLocation=\""
        + "http://www.openarchives.org/OAI/2.0/ http://www.openarchives.org/OAI/2.0/OAI-PMH.xsd\">"
        + "<responseDate>2026-12-09T00:00:00Z</responseDate><request>oai</request>";

    private final HarvestedCollectionService harvestedCollectionService =
        HarvestServiceFactory.getInstance().getHarvestedCollectionService();

    private final HarvestedItemService harvestedItemService =
        HarvestServiceFactory.getInstance().getHarvestedItemService();
    private final ItemService itemService = ContentServiceFactory.getInstance().getItemService();
    private final ConfigurationService configurationService =
        DSpaceServicesFactory.getInstance().getConfigurationService();

    private MockWebServer oaiServer;

    @Before
    public void startOaiServer() throws Exception {
        oaiServer = new MockWebServer();
        oaiServer.setDispatcher(new EmptyOaiSource());
        oaiServer.start();
    }

    @After
    public void stopOaiServer() throws Exception {
        oaiServer.shutdown();
    }

    @Test
    public void harvestedItemWithoutHandleGetsOneHandle() throws Exception {
        List<String> handles = harvestOneRecord("<dc:identifier>record 1</dc:identifier>");
        assertEquals("one new handle, but was " + handles, 1, handles.size());
    }

    @Test
    public void harvestedItemKeepsOnlyTheHandleOfTheSource() throws Exception {
        assertEquals(List.of("11858/record-1"),
                     harvestOneRecord("<dc:identifier>http://hdl.handle.net/11858/record-1</dc:identifier>"));
    }

    /**
     * Harvest one record as an instance that gives handles to new submissions and has its own prefix.
     *
     * @return handles of the new item
     */
    private List<String> harvestOneRecord(String identifier) throws Exception {
        configurationService.setProperty("identifiers.submission.register", true);
        configurationService.setProperty("handle.canonical.prefix", "http://hdl.handle.net/");
        configurationService.setProperty("handle.additional.prefixes", "11858");
        configurationService.setProperty("oai.harvester.rejectedHandlePrefix", "myTestHandle");
        oaiServer.setDispatcher(new EmptyOaiSource() {
            @Override
            protected String listRecords(RecordedRequest request) {
                return "<ListRecords><record><header><identifier>oai:source:1</identifier>"
                    + "<datestamp>2026-12-01T00:00:00Z</datestamp></header><metadata>"
                    + "<oai_dc:dc xmlns:oai_dc=\"http://www.openarchives.org/OAI/2.0/oai_dc/\" "
                    + "xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>Record</dc:title>" + identifier
                    + "</oai_dc:dc></metadata></record></ListRecords>";
            }
        });
        context.turnOffAuthorisationSystem();
        Collection collection = createHarvestedCollection();
        context.restoreAuthSystemState();
        context.commit();

        runDSpaceScript("harvest", "-r", "-c", collection.getID().toString(), "-e", admin.getEmail());

        collection = context.reloadEntity(collection);
        HarvestedCollection after = context.reloadEntity(harvestedCollectionService.find(context, collection));
        assertEquals("Harvest from " + after.getOaiSource() + " successful", after.getHarvestMessage());
        Item item = harvestedItemService.getItemByOAIId(context, "oai:source:1", collection);
        assertEquals(item.getHandles().stream().map(handle -> "http://hdl.handle.net/" + handle.getHandle()).toList(),
                     itemService.getMetadata(item, "dc", "identifier", Item.ANY, Item.ANY).stream()
                                .map(MetadataValue::getValue).filter(value -> value.contains("hdl.handle.net"))
                                .distinct().toList());
        return item.getHandles().stream().map(Handle::getHandle).toList();
    }

    private Collection createHarvestedCollection() throws Exception {
        Community community = CommunityBuilder.createCommunity(context).build();
        Collection collection = CollectionBuilder.createCollection(context, community).build();
        HarvestedCollection harvestRow = harvestedCollectionService.create(context, collection);
        harvestRow.setHarvestParams(HarvestedCollection.TYPE_DMD, oaiServer.url("/oai/request").toString(),
                                    "all", "dc");
        harvestedCollectionService.update(context, harvestRow);
        return collection;
    }

    @Test
    public void aRunStartedByHandRetriesACollectionInUnknownErrorStatus() throws Exception {
        context.turnOffAuthorisationSystem();
        Collection collection = createHarvestedCollection();
        HarvestedCollection harvestRow = harvestedCollectionService.find(context, collection);
        // the status a harvest leaves when records were postponed, and the one the scheduler skips
        harvestRow.setHarvestStatus(HarvestedCollection.STATUS_UNKNOWN_ERROR);
        harvestedCollectionService.update(context, harvestRow);
        context.restoreAuthSystemState();
        context.commit();

        // before, the harvester refused to start with "Provided collection is not set up for harvesting"
        runDSpaceScript("harvest", "-r", "-c", collection.getID().toString(), "-e", admin.getEmail());

        context.uncacheEntity(harvestRow);
        HarvestedCollection after = harvestedCollectionService.find(context, context.reloadEntity(collection));
        assertEquals(HarvestedCollection.STATUS_READY, after.getHarvestStatus());
        assertEquals("OAI server did not contain any updates", after.getHarvestMessage());
    }

    /**
     * An OAI-PMH source that offers oai_dc and has no records.
     */
    private static class EmptyOaiSource extends Dispatcher {
        @Override
        public MockResponse dispatch(RecordedRequest request) {
            String path = String.valueOf(request.getPath());
            String body;
            if (path.contains("verb=Identify")) {
                body = "<Identify><repositoryName>test</repositoryName><baseURL>oai</baseURL>"
                    + "<protocolVersion>2.0</protocolVersion><adminEmail>a@b.c</adminEmail>"
                    + "<earliestDatestamp>2000-01-01T00:00:00Z</earliestDatestamp><deletedRecord>no</deletedRecord>"
                    + "<granularity>YYYY-MM-DDThh:mm:ssZ</granularity></Identify>";
            } else if (path.contains("verb=ListMetadataFormats")) {
                body = "<ListMetadataFormats><metadataFormat><metadataPrefix>oai_dc</metadataPrefix>"
                    + "<schema>x</schema><metadataNamespace>http://www.openarchives.org/OAI/2.0/oai_dc/"
                    + "</metadataNamespace></metadataFormat></ListMetadataFormats>";
            } else if (request.getRequestUrl().queryParameter("until").matches(".*T\\d\\d:\\d\\d:\\d\\dZ")) {
                body = listRecords(request);
            } else {
                body = "<error code=\"badArgument\">until is not a date in this granularity</error>";
            }
            return new MockResponse().setHeader("Content-Type", "text/xml; charset=utf-8")
                                     .setBody(OAI_ROOT + body + "</OAI-PMH>");
        }

        protected String listRecords(RecordedRequest request) {
            return "<error code=\"noRecordsMatch\">no records</error>";
        }
    }
}
