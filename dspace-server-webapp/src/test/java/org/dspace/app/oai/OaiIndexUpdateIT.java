/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.oai;

import static com.jayway.jsonpath.JsonPath.read;
import static org.dspace.app.rest.matcher.MetadataMatcher.matchMetadata;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.data.rest.webmvc.RestMediaTypes.TEXT_URI_LIST_VALUE;
import static org.springframework.http.MediaType.parseMediaType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ws.rs.core.MediaType;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.pool2.KeyedObjectPool;
import org.apache.solr.client.solrj.SolrClient;
import org.apache.solr.client.solrj.SolrQuery;
import org.apache.solr.client.solrj.SolrServerException;
import org.apache.solr.common.SolrException;
import org.dspace.app.rest.model.ResourcePolicyRest;
import org.dspace.app.rest.model.patch.ReplaceOperation;
import org.dspace.app.rest.test.AbstractControllerIntegrationTest;
import org.dspace.authorize.ResourcePolicy;
import org.dspace.authorize.factory.AuthorizeServiceFactory;
import org.dspace.authorize.service.AuthorizeService;
import org.dspace.builder.BitstreamBuilder;
import org.dspace.builder.ClarinLicenseBuilder;
import org.dspace.builder.ClarinLicenseLabelBuilder;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.GroupBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.builder.ProcessBuilder;
import org.dspace.builder.WorkspaceItemBuilder;
import org.dspace.content.Bitstream;
import org.dspace.content.BitstreamFormat;
import org.dspace.content.Collection;
import org.dspace.content.DSpaceObject;
import org.dspace.content.Item;
import org.dspace.content.clarin.ClarinLicense;
import org.dspace.content.clarin.ClarinLicenseLabel;
import org.dspace.content.service.BitstreamFormatService;
import org.dspace.content.service.CollectionService;
import org.dspace.content.service.ItemService;
import org.dspace.content.service.clarin.ClarinLicenseLabelService;
import org.dspace.content.service.clarin.ClarinLicenseService;
import org.dspace.core.Constants;
import org.dspace.core.Context;
import org.dspace.core.CoreHelpers;
import org.dspace.core.HibernateDBConnection;
import org.dspace.eperson.Group;
import org.dspace.eperson.factory.EPersonServiceFactory;
import org.dspace.eperson.service.GroupService;
import org.dspace.event.Event;
import org.dspace.event.factory.EventServiceFactory;
import org.dspace.handle.factory.HandleServiceFactory;
import org.dspace.handle.service.HandleService;
import org.dspace.services.ConfigurationService;
import org.dspace.solr.MockSolrServer;
import org.dspace.utils.SpecialItemService;
import org.dspace.xoai.app.XOAI;
import org.dspace.xoai.data.DSpaceItem;
import org.dspace.xoai.services.api.cache.XOAICacheService;
import org.dspace.xoai.services.api.cache.XOAILastCompilationCacheService;
import org.dspace.xoai.services.api.xoai.ItemRepositoryResolver;
import org.dspace.xoai.services.impl.solr.DSpaceSolrServerResolver;
import org.dspace.xoai.solr.exceptions.DSpaceSolrIndexerException;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The OAI index and the stored OAI answers follow every change of an item, without a run of
 * {@code dspace oai import}.
 */
@TestPropertySource(properties = {"oai.enabled = true"})
public class OaiIndexUpdateIT extends AbstractControllerIntegrationTest {

    private static final String TITLE = "Item that OAI follows";
    private static final String CONSUMERS = "event.dispatcher.default.consumers";

    @Autowired
    private CollectionService collectionService;

    @Autowired
    private ItemService itemService;

    @Autowired
    private BitstreamFormatService bitstreamFormatService;

    @Autowired
    private ClarinLicenseService clarinLicenseService;

    @Autowired
    private ClarinLicenseLabelService clarinLicenseLabelService;

    @Autowired
    private ConfigurationService configurationService;

    @Autowired
    private ItemRepositoryResolver itemRepositoryResolver;

    @Autowired
    private AutowireCapableBeanFactory beanFactory;

    private final AuthorizeService authorizeService = AuthorizeServiceFactory.getInstance().getAuthorizeService();
    private final GroupService groupService = EPersonServiceFactory.getInstance().getGroupService();
    private final HandleService handleService = HandleServiceFactory.getInstance().getHandleService();

    private MockSolrServer mockOAISolr;
    private Collection collection;
    private Item item;
    private Bitstream bitstream;
    private String adminToken;

    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();

        mockOAISolr = new MockSolrServer("oai");
        useSolr(mockOAISolr.getSolrServer());
        configurationService.addPropertyValue(CONSUMERS, "oai");
        forgetDispatchers();

        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context).withName("Parent Community").build();
        collection = CollectionBuilder.createCollection(context, parentCommunity).withName("Collection").build();
        item = ItemBuilder.createItem(context, collection).withTitle(TITLE).withIssueDate("2023-01-01").build();
        try (InputStream is = IOUtils.toInputStream("text", StandardCharsets.UTF_8)) {
            bitstream = BitstreamBuilder.createBitstream(context, item, is)
                    .withName("old-name.txt").withMimeType("text/plain").build();
        }
        context.restoreAuthSystemState();
        context.commit();

        adminToken = getAuthToken(admin.getEmail(), password);
    }

    @After
    public void tearDownOAI() throws Exception {
        configurationService.reloadConfig();
        forgetDispatchers();
        useSolr(null);
        mockOAISolr.destroy();
    }

    @Test
    public void itemWithoutAnonymousReadIsListedAsDeleted() throws Exception {
        assertThat(listRecords(), containsString(TITLE));

        deleteAnonymousRead(item);

        String records = listRecords();
        assertThat(records, not(containsString(TITLE)));
        assertThat(records, containsString("status=\"deleted\""));
        assertThat(getRecord("oai_dc"), not(containsString(TITLE)));
    }

    @Test
    public void itemComesBackWithAnonymousRead() throws Exception {
        deleteAnonymousRead(item);

        ResourcePolicyRest policy = new ResourcePolicyRest();
        policy.setAction(Constants.actionText[Constants.READ]);
        getClient(adminToken).perform(post("/api/authz/resourcepolicies")
                        .content(new ObjectMapper().writeValueAsBytes(policy))
                        .param("resource", item.getID().toString())
                        .param("group", groupService.findByName(context, Group.ANONYMOUS).getID().toString())
                        .contentType(contentType))
                .andExpect(status().isCreated());

        assertThat(listRecords(), containsString(TITLE));
        assertThat(getRecord("oai_dc"), containsString(TITLE));
    }

    @Test
    public void itemDeletedWithItsCollectionLeavesOai() throws Exception {
        getClient(adminToken).perform(delete("/api/core/collections/" + collection.getID()))
                .andExpect(status().isNoContent());

        assertThat(listRecords(), not(containsString(TITLE)));
    }

    @Test
    public void itemDeletedWithItsCommunityLeavesOai() throws Exception {
        getClient(adminToken).perform(delete("/api/core/communities/" + parentCommunity.getID()))
                .andExpect(status().isNoContent());

        assertThat(listRecords(), not(containsString(TITLE)));
    }

    @Test
    public void collectionWithoutHandleIsDeleted() throws Exception {
        context.turnOffAuthorisationSystem();
        Collection other = CollectionBuilder.createCollection(context, parentCommunity).withName("Other").build();
        handleService.unbindHandle(context, other);
        context.restoreAuthSystemState();

        getClient(adminToken).perform(delete("/api/core/collections/" + other.getID()))
                .andExpect(status().isNoContent());
    }

    @Test
    public void itemOfCollectionWithoutHandleStaysInOai() throws Exception {
        context.turnOffAuthorisationSystem();
        Collection other = CollectionBuilder.createCollection(context, parentCommunity).withName("Other").build();
        handleService.unbindHandle(context, context.reloadEntity(collection));
        handleService.unbindHandle(context, context.reloadEntity(parentCommunity));
        context.restoreAuthSystemState();

        getClient(adminToken).perform(post("/api/core/items/" + item.getID() + "/mappedCollections")
                        .contentType(parseMediaType(TEXT_URI_LIST_VALUE))
                        .content("https://localhost:8080/spring-rest/api/core/collections/" + other.getID()))
                .andExpect(status().isNoContent());

        String records = listRecords();
        assertThat(records, containsString(TITLE));
        assertThat(records, containsString("col_" + other.getHandle().replace("/", "_")));
    }

    @Test
    public void mappedItemStaysInOaiAfterTheOtherCollectionIsDeleted() throws Exception {
        context.turnOffAuthorisationSystem();
        Collection other = CollectionBuilder.createCollection(context, parentCommunity).withName("Other").build();
        Item mapped = ItemBuilder.createItem(context, collection).withTitle("Mapped item").build();
        collectionService.addItem(context, other, mapped);
        context.restoreAuthSystemState();
        context.commit();

        getClient(adminToken).perform(delete("/api/core/collections/" + other.getID()))
                .andExpect(status().isNoContent());

        String records = listRecords();
        assertThat(records, containsString("Mapped item"));
        assertThat(records, not(containsString("col_" + other.getHandle().replace("/", "_"))));
    }

    @Test
    public void movedItemIsInItsNewCollection() throws Exception {
        context.turnOffAuthorisationSystem();
        Collection other = CollectionBuilder.createCollection(context, parentCommunity).withName("Other").build();
        context.restoreAuthSystemState();

        getClient(adminToken).perform(put("/api/core/items/" + item.getID() + "/owningCollection")
                        .contentType(parseMediaType(TEXT_URI_LIST_VALUE))
                        .content("https://localhost:8080/spring-rest/api/core/collections/" + other.getID()))
                .andExpect(status().isOk());

        String records = listRecords();
        assertThat(records, containsString("col_" + other.getHandle().replace("/", "_")));
        assertThat(records, not(containsString("col_" + collection.getHandle().replace("/", "_"))));
    }

    @Test
    public void mappedItemIsAlsoInTheOtherCollection() throws Exception {
        context.turnOffAuthorisationSystem();
        Collection other = CollectionBuilder.createCollection(context, parentCommunity).withName("Other").build();
        context.restoreAuthSystemState();
        String mappedCollections = "/api/core/items/" + item.getID() + "/mappedCollections";
        String otherSet = "col_" + other.getHandle().replace("/", "_");

        getClient(adminToken).perform(post(mappedCollections)
                        .contentType(parseMediaType(TEXT_URI_LIST_VALUE))
                        .content("https://localhost:8080/spring-rest/api/core/collections/" + other.getID()))
                .andExpect(status().isNoContent());
        assertThat(listRecords(), containsString(otherSet));

        getClient(adminToken).perform(delete(mappedCollections + "/" + other.getID()))
                .andExpect(status().isNoContent());
        assertThat(listRecords(), not(containsString(otherSet)));
    }

    @Test
    public void itemThatCannotBeIndexedIsNotListed() throws Exception {
        AuthorizeService brokenService = mock(AuthorizeService.class);
        when(brokenService.authorizeActionBoolean(any(), any(), anyInt())).thenThrow(new RuntimeException());
        XOAI indexer = newIndexer();
        ReflectionTestUtils.setField(indexer, "authorizeService", brokenService);

        indexer.update(Set.of(item.getID()));

        assertThat(listRecords(), not(containsString(TITLE)));
    }

    @Test
    public void embargoFromTheAccessControlTabIsInOai() throws Exception {
        assertThat(listRecords(), containsString(TITLE));
        assertThat(getRecord("oai_dc"), containsString(TITLE));

        changeAccess("{\"name\": \"embargo\", \"startDate\": \"" + LocalDate.now().plusYears(1) + "\"}");
        assertThat(listRecords(), not(containsString(TITLE)));
        assertThat(getRecord("oai_dc"), not(containsString(TITLE)));

        changeAccess("{\"name\": \"openaccess\"}");
        assertThat(listRecords(), containsString(TITLE));
        assertThat(getRecord("oai_dc"), containsString(TITLE));
    }

    @Test
    public void uploadedAndDeletedFileIsInOai() throws Exception {
        assertThat(getRecord("cmdi"), containsString("old-name.txt"));

        String bundle = "/api/core/bundles/" + bitstream.getBundles().get(0).getID() + "/bitstreams";
        getClient(adminToken).perform(multipart(bundle)
                        .file(new MockMultipartFile("file", "second-file.txt", "text/plain", "text".getBytes())))
                .andExpect(status().isCreated());
        assertThat(getRecord("cmdi"), containsString("second-file.txt"));

        getClient(adminToken).perform(delete("/api/core/bitstreams/" + bitstream.getID()))
                .andExpect(status().isNoContent());
        assertThat(getRecord("cmdi"), not(containsString("old-name.txt")));
    }

    @Test
    public void firstImportIsFullAlsoAfterAChange() throws Exception {
        XOAI importer = newIndexer();
        // No import has run yet, the index has only what the consumer added
        ReflectionTestUtils.setField(importer, "xoaiLastCompilationCacheService",
                mock(XOAILastCompilationCacheService.class));
        mockOAISolr.getSolrServer().deleteByQuery("item.id:" + item.getID());
        context.turnOffAuthorisationSystem();
        ItemBuilder.createItem(context, context.reloadEntity(collection)).withTitle("Newer item").build();
        context.restoreAuthSystemState();
        context.commit();
        assertThat(listRecords(), allOf(not(containsString(TITLE)), containsString("Newer item")));

        importer.index();
        beanFactory.getBean(XOAICacheService.class).deleteAll();

        assertThat(listRecords(), allOf(containsString(TITLE), containsString("Newer item")));
    }

    @Test
    public void previousVersionThatLeftTheArchiveLeavesOai() throws Exception {
        assertThat(listRecords(), containsString(TITLE));

        // The same change as in VersioningConsumer with versioning.unarchive.previous.version
        item = context.reloadEntity(item);
        item.setArchived(false);
        context.addEvent(new Event(Event.MODIFY, Constants.ITEM, item.getID(), null));
        context.commit();

        assertThat(listRecords(), not(containsString(TITLE)));
    }

    @Test
    public void importFindsAChangeOlderThanTheNewestRecord() throws Exception {
        XOAI importer = newIndexer();
        importer.index();

        changeTitleWithoutOai("Title that OAI missed");
        context.turnOffAuthorisationSystem();
        ItemBuilder.createItem(context, context.reloadEntity(collection)).withTitle("Newer item").build();
        context.commit();
        context.restoreAuthSystemState();
        assertThat(listRecords(), allOf(containsString(TITLE), containsString("Newer item")));

        importer.index();
        beanFactory.getBean(XOAICacheService.class).deleteAll();

        assertThat(listRecords(), containsString("Title that OAI missed"));
    }

    /**
     * The dispatcher without the OAI consumer stands for a change that did not get into the index.
     */
    private void changeTitleWithoutOai(String title) throws Exception {
        context.turnOffAuthorisationSystem();
        context.setDispatcher("noindex");
        item = context.reloadEntity(item);
        itemService.setMetadataSingleValue(context, item, "dc", "title", null, null, title);
        itemService.update(context, item);
        context.commit();
        context.setDispatcher(null);
        context.restoreAuthSystemState();
    }

    @Test
    public void importFindsTheEndOfAnEmbargoOfAnItem() throws Exception {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        createNewerItem();
        setEmbargoEnd(item, LocalDate.now().plusDays(1));
        runImport(true);
        assertThat(listRecords(), not(containsString(TITLE)));
        runImport(false);
        assertThat(listRecords(), not(containsString(TITLE)));

        setEmbargoEnd(item, yesterday);
        runImport(false);
        assertThat(listRecordsFrom(yesterday), containsString(TITLE));
    }

    @Test
    public void importFindsTheEndOfAnEmbargoForAGroupThatContainsAnonymous() throws Exception {
        context.turnOffAuthorisationSystem();
        Group everybody = GroupBuilder.createGroup(context).withName("Everybody").build();
        groupService.addMember(context, everybody, groupService.findByName(context, Group.ANONYMOUS));
        groupService.update(context, everybody);
        for (ResourcePolicy policy : authorizeService.getPoliciesActionFilter(
                context, context.reloadEntity(bitstream), Constants.READ)) {
            policy.setGroup(everybody);
        }
        context.restoreAuthSystemState();
        context.commit();

        importFindsTheEndOfAnEmbargoOfAFile();
    }

    @Test
    public void gapInTheOrderOfFilesDoesNotStopTheImport() throws Exception {
        context.turnOffAuthorisationSystem();
        try (InputStream is = IOUtils.toInputStream("text", StandardCharsets.UTF_8)) {
            BitstreamBuilder.createBitstream(context, context.reloadEntity(item), is, "OTHER").build();
        }
        context.restoreAuthSystemState();
        context.commit();

        // The list of the files of the second bundle is then [null, file]
        setOrderOfFilesOutsideOfOriginal(1);
        runImport(true);
        String records = listRecords();
        setOrderOfFilesOutsideOfOriginal(0);
        assertThat(records, containsString(TITLE));
    }

    private void setOrderOfFilesOutsideOfOriginal(int order) throws Exception {
        ((HibernateDBConnection) CoreHelpers.getDBConnection(context)).getSession()
                .createNativeMutationQuery("UPDATE bundle2bitstream SET bitstream_order = " + order
                        + " WHERE bitstream_id <> :id").setParameter("id", bitstream.getID()).executeUpdate();
        context.commit();
        context.uncacheEntities();
    }

    @Test
    public void itemWithGapsInTheOrderOfFilesIsInOaiWithAllItsFiles() throws Exception {
        createSecondFile();
        runImport(true);
        String accessStatus = accessStatus(getCompiledItem());
        String anonymousAccess = anonymousAccess(getRecord("ccmm-xml"));

        String compiled;
        String record;
        setOrderOfFiles("bitstream_order * 2 + 1");
        try {
            runImport(true);
            compiled = getCompiledItem();
            record = getRecord("ccmm-xml");
        } finally {
            setOrderOfFiles("(bitstream_order - 1) / 2");
        }
        assertThat(compiled, allOf(containsString(">old-name.txt<"), containsString(">second-name.txt<")));
        assertEquals(accessStatus, accessStatus(compiled));
        assertEquals(anonymousAccess, anonymousAccess(record));
    }

    @Test
    public void availableDateOfAnItemWithGapsInTheOrderOfFiles() throws Exception {
        createSecondFile();
        String uri = itemService.getMetadataFirstValue(
                context.reloadEntity(item), "dc", "identifier", "uri", Item.ANY);
        String date = SpecialItemService.getAvailable(uri);
        assertNotNull(date);

        setOrderOfFiles("bitstream_order * 2 + 1");
        try {
            assertEquals(date, SpecialItemService.getAvailable(uri));
        } finally {
            setOrderOfFiles("(bitstream_order - 1) / 2");
        }
    }

    private void createSecondFile() throws Exception {
        context.turnOffAuthorisationSystem();
        try (InputStream is = IOUtils.toInputStream("text", StandardCharsets.UTF_8)) {
            BitstreamBuilder.createBitstream(context, context.reloadEntity(item), is)
                    .withName("second-name.txt").withMimeType("text/plain").build();
        }
        context.restoreAuthSystemState();
        context.commit();
    }

    /**
     * With "bitstream_order * 2 + 1" the list of the files is [null, file, null, file].
     */
    private void setOrderOfFiles(String order) throws Exception {
        ((HibernateDBConnection) CoreHelpers.getDBConnection(context)).getSession()
                .createNativeMutationQuery("UPDATE bundle2bitstream SET bitstream_order = " + order).executeUpdate();
        context.commit();
        context.uncacheEntities();
    }

    private String getCompiledItem() throws Exception {
        return (String) mockOAISolr.getSolrServer().query(new SolrQuery("item.id:" + item.getID())).getResults()
                .get(0).getFieldValue("item.compile");
    }

    private String accessStatus(String compiled) {
        String status = StringUtils.substringBetween(compiled, "name=\"access-status\">", "</element>");
        assertNotNull(status);
        return status;
    }

    @Test
    public void importSkipsAnItemThatCannotBeIndexed() throws Exception {
        createNewerItem();
        XOAI importer = newIndexerThatCannotIndexTheItem(true);

        PrintStream originalErr = System.err;
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
        try {
            importer.index();
        } finally {
            System.setErr(originalErr);
        }

        assertThat(listRecords(), allOf(containsString("Newer item"), not(containsString(TITLE))));
        assertThat(err.toString(StandardCharsets.UTF_8), containsString("Skipped because of an error: 1"));
    }

    @Test
    public void skippedItemDoesNotStayInTheMemory() throws Exception {
        XOAI importer = newIndexerThatCannotIndexTheItem(true);
        Context importContext = spy((Context) ReflectionTestUtils.getField(importer, "context"));
        ReflectionTestUtils.setField(importer, "context", importContext);

        importer.index();

        verify(importContext).uncacheEntity(item);
    }

    @Test
    public void nextImportTakesASkippedItemAgain() throws Exception {
        runImport(true);
        changeTitleWithoutOai("Title that OAI missed");
        createNewerItem();
        newIndexerThatCannotIndexTheItem(false).index();
        beanFactory.getBean(XOAICacheService.class).deleteAll();
        assertThat(listRecords(), containsString(TITLE));

        runImport(false);
        assertThat(listRecords(), containsString("Title that OAI missed"));
    }

    @Test
    public void nextImportTakesAnItemThatAFullImportSkipped() throws Exception {
        createNewerItem();
        runImport(true);
        newIndexerThatCannotIndexTheItem(true).index();
        beanFactory.getBean(XOAICacheService.class).deleteAll();
        assertThat(listRecords(), not(containsString(TITLE)));

        runImport(false);
        assertThat(listRecords(), containsString(TITLE));
    }

    @Test
    public void nextImportTakesASkippedItemAgainAlsoAfterANewerItem() throws Exception {
        context.turnOffAuthorisationSystem();
        Item older = ItemBuilder.createItem(context, context.reloadEntity(collection)).withTitle("Older item").build();
        context.commit();
        context.reloadEntity(older).setLastModified(Instant.now().minus(Duration.ofDays(20)));
        context.commit();
        context.restoreAuthSystemState();
        runImport(true);
        // A change of an item whose record cannot be built takes the item out of the index
        newIndexerThatCannotIndexTheItem(false).update(Set.of(item.getID()));
        newIndexerThatCannotIndexTheItem(false).index();
        createNewerItem();

        runImport(false);
        assertThat(listRecords(), containsString(TITLE));
    }

    @Test
    public void indexIsNotClearedWhenTheDateOfTheImportCannotBeStored() throws Exception {
        XOAILastCompilationCacheService brokenService = mock(XOAILastCompilationCacheService.class);
        doThrow(new IOException("Permission denied")).when(brokenService).put(any());
        XOAI importer = new XOAI(new Context(), true, false);
        beanFactory.autowireBean(importer);
        ReflectionTestUtils.setField(importer, "xoaiLastCompilationCacheService", brokenService);
        assertThrows(DSpaceSolrIndexerException.class, importer::index);

        beanFactory.getBean(XOAICacheService.class).deleteAll();
        assertThat(listRecords(), containsString(TITLE));
    }

    @Test
    public void nextImportTakesAllItemsWhenAFullImportEndedAfterTheIndexWasCleared() throws Exception {
        runImport(true);
        SolrClient solr = mockOAISolr.getSolrServer();
        SolrClient solrWithTimeout = mock(SolrClient.class, delegatesTo(solr));
        doThrow(new SolrServerException("timeout")).when(solrWithTimeout).commit();
        useSolr(solrWithTimeout);
        assertThrows(DSpaceSolrIndexerException.class, () -> runImport(true));
        useSolr(solr);
        solr.commit();
        createNewerItem();

        runImport(false);
        assertThat(listRecords(), allOf(containsString(TITLE), containsString("Newer item")));
    }

    private XOAI newIndexerThatCannotIndexTheItem(boolean clean) throws Exception {
        AuthorizeService brokenService = mock(AuthorizeService.class, delegatesTo(authorizeService));
        doThrow(new IllegalStateException("broken item")).when(brokenService)
                .authorizeActionBoolean(any(), eq(item), anyInt());
        XOAI indexer = new XOAI(new Context(), clean, false);
        beanFactory.autowireBean(indexer);
        ReflectionTestUtils.setField(indexer, "authorizeService", brokenService);
        return indexer;
    }

    @Test
    public void failedImportEndsWithAnError() {
        useSolr(brokenSolr());
        assertThrows(SolrException.class, () -> XOAI.main(new String[] {"import", "-c"}));
    }

    @Test
    public void importEndsWithAnErrorWhenEveryItemWasSkipped() throws Exception {
        // The record of an item cannot be built when its last change is in the future
        context.reloadEntity(item).setLastModified(Instant.now().plus(Duration.ofDays(1)));
        context.commit();
        assertThrows(DSpaceSolrIndexerException.class, () -> XOAI.main(new String[] {"import", "-c"}));
    }

    @Test
    public void embargoOfAFileThatIsNotInTheRecordIsIgnored() throws Exception {
        context.turnOffAuthorisationSystem();
        Bitstream thumbnail;
        try (InputStream is = IOUtils.toInputStream("image", StandardCharsets.UTF_8)) {
            thumbnail = BitstreamBuilder.createBitstream(context, context.reloadEntity(item), is, "THUMBNAIL").build();
        }
        context.restoreAuthSystemState();
        setEmbargoEnd(thumbnail, LocalDate.now().plusDays(1));
        runImport(true);
        assertEquals(0, countOfItemsThatWillChange());
    }

    @Test
    public void embargoOfAFileCountsAlsoWhenTheFilesAreNotInTheRecord() throws Exception {
        configurationService.setProperty("oai.bundle.excluded", "ORIGINAL");
        setEmbargoEnd(bitstream, LocalDate.now().plusDays(1));
        runImport(true);
        assertEquals(1, countOfItemsThatWillChange());
    }

    @Test
    public void importFindsTheEndOfAnEmbargoOfAFile() throws Exception {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        String open = anonymousAccess(getRecord("ccmm-xml"));
        createNewerItem();
        setEmbargoEnd(bitstream, LocalDate.now().plusDays(1));
        runImport(true);
        assertThat(anonymousAccess(getRecord("ccmm-xml")), not(open));
        runImport(false);
        assertThat(anonymousAccess(getRecord("ccmm-xml")), not(open));
        assertThat(listRecordsFrom(yesterday), not(containsString(TITLE)));

        setEmbargoEnd(bitstream, yesterday);
        runImport(false);
        assertEquals(open, anonymousAccess(getRecord("ccmm-xml")));
        assertThat(listRecordsFrom(yesterday), containsString(TITLE));
        assertEquals("the item is not imported again every day", 0, countOfItemsThatWillChange());
    }

    @Test
    public void importFindsTheEndOfAnEmbargoOfALicenseThatIsNotInTheListOfFiles() throws Exception {
        configurationService.setProperty("oai.bundle.excluded", "LICENSE");
        String text = "I grant the license";
        String textInTheRecord = Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
        context.turnOffAuthorisationSystem();
        Bitstream license;
        try (InputStream is = IOUtils.toInputStream(text, StandardCharsets.UTF_8)) {
            license = BitstreamBuilder.createBitstream(context, context.reloadEntity(item), is, "LICENSE").build();
        }
        // A license of an archived item has no rights on its own
        authorizeService.addPolicy(context, license, Constants.READ,
            groupService.findByName(context, Group.ANONYMOUS));
        context.commit();
        context.restoreAuthSystemState();
        createNewerItem();
        runImport(true);
        assertThat(getCompiledItem(), containsString(textInTheRecord));

        setEmbargoEnd(license, LocalDate.now().plusDays(1));
        runImport(true);
        assertThat(getCompiledItem(), not(containsString(textInTheRecord)));

        setEmbargoEnd(license, LocalDate.now().minusDays(1));
        runImport(false);
        assertThat(getCompiledItem(), containsString(textInTheRecord));
    }

    @Test
    public void embargoIsFollowedWhenTheServerIsBehindUtc() throws Exception {
        String open = anonymousAccess(getRecord("ccmm-xml"));
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        setEmbargoEnd(bitstream, tomorrow);
        try (MockedStatic<LocalDate> date = mockStatic(LocalDate.class, call ->
                Arrays.asList(call.getArguments()).contains(ZoneOffset.UTC) ? tomorrow : call.callRealMethod())) {
            runImport(true);
        }
        assertThat(anonymousAccess(getRecord("ccmm-xml")), not(open));
        assertEquals(1, countOfItemsThatWillChange());
    }

    private long countOfItemsThatWillChange() throws Exception {
        return mockOAISolr.getSolrServer().query(new SolrQuery("item.willChangeStatus:true")).getResults()
                .getNumFound();
    }

    @Test
    public void newFileNameIsInOai() throws Exception {
        assertThat(getRecord("cmdi"), containsString("old-name.txt"));

        ReplaceOperation rename = new ReplaceOperation("/metadata/dc.title/0/value", "new-name.txt");
        getClient(adminToken).perform(patch("/api/core/bitstreams/" + bitstream.getID())
                        .content(getPatchContent(List.of(rename)))
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metadata", matchMetadata("dc.title", "new-name.txt")));

        assertThat(getRecord("cmdi"), containsString("new-name.txt"));
    }

    @Test
    public void newFilePolicyIsInOai() throws Exception {
        String before = getRecord("ccmm-xml");

        deleteAnonymousRead(bitstream);

        assertThat(anonymousAccess(getRecord("ccmm-xml")), not(anonymousAccess(before)));
    }

    @Test
    public void newFileFormatIsInOai() throws Exception {
        assertThat(getRecord("cmdi"), not(containsString("application/pdf")));

        BitstreamFormat pdf = bitstreamFormatService.findByMIMEType(context, "application/pdf");
        getClient(adminToken).perform(put("/api/core/bitstreams/" + bitstream.getID() + "/format")
                        .contentType(parseMediaType(TEXT_URI_LIST_VALUE))
                        .content("https://localhost:8080/spring-rest/api/core/bitstreamformats/" + pdf.getID()))
                .andExpect(status().isOk());

        assertThat(getRecord("cmdi"), containsString("application/pdf"));
    }

    @Test
    public void newLicenseIsInOai() throws Exception {
        context.turnOffAuthorisationSystem();
        ClarinLicenseLabel label = ClarinLicenseLabelBuilder.createClarinLicenseLabel(context).build();
        label.setLabel("PUB");
        label.setTitle("Publicly Available");
        clarinLicenseLabelService.update(context, label);
        ClarinLicense license = ClarinLicenseBuilder.createClarinLicense(context).build();
        license.setName("Licence of the item");
        license.setDefinition("http://example.org/licence");
        license.setLicenseLabels(new HashSet<>(List.of(label)));
        clarinLicenseService.update(context, license);
        context.restoreAuthSystemState();

        getClient(adminToken).perform(put("/api/core/items/" + item.getID() + "/bundles")
                        .param("licenseID", license.getID().toString()))
                .andExpect(status().isOk());

        assertThat(getRecord("oai_dc"), containsString("http://example.org/licence"));
    }

    @Test
    public void submissionIsNotIndexed() throws Exception {
        context.turnOffAuthorisationSystem();
        configurationService.setProperty("identifiers.submission.register", true);
        Item submitted;
        try (InputStream is = IOUtils.toInputStream("text", StandardCharsets.UTF_8)) {
            submitted = WorkspaceItemBuilder.createWorkspaceItem(context, collection).withTitle("Not finished")
                    .withFulltext("draft.txt", "draft.txt", is).build().getItem();
        }
        context.restoreAuthSystemState();
        assertNotNull(submitted.getHandle());

        deleteAnonymousRead(submitted.getBundles("ORIGINAL").get(0).getBitstreams().get(0));

        SolrQuery query = new SolrQuery("item.id:" + submitted.getID());
        assertEquals(0, mockOAISolr.getSolrServer().query(query).getResults().getNumFound());
    }

    @Test
    public void itemIsMovedAlsoWithoutOaiIndex() throws Exception {
        context.turnOffAuthorisationSystem();
        Collection other = CollectionBuilder.createCollection(context, parentCommunity).withName("Other").build();
        context.restoreAuthSystemState();
        useSolr(brokenSolr());

        getClient(adminToken).perform(put("/api/core/items/" + item.getID() + "/owningCollection")
                        .contentType(parseMediaType(TEXT_URI_LIST_VALUE))
                        .content("https://localhost:8080/spring-rest/api/core/collections/" + other.getID()))
                .andExpect(status().isOk());
    }

    @Test
    public void itemIsDeletedAlsoWithoutOaiIndex() throws Exception {
        useSolr(brokenSolr());

        getClient(adminToken).perform(delete("/api/core/items/" + item.getID()))
                .andExpect(status().isNoContent());
        getClient(adminToken).perform(get("/api/core/items/" + item.getID()))
                .andExpect(status().isNotFound());
    }

    /**
     * The event consumer has its own Spring context, but all of them share the Solr client.
     */
    private void useSolr(SolrClient client) {
        ReflectionTestUtils.setField(DSpaceSolrServerResolver.class, "server", client);
        ReflectionTestUtils.setField(itemRepositoryResolver, "itemRepository", null);
    }

    private SolrClient brokenSolr() {
        return mock(SolrClient.class, invocation -> {
            throw new SolrException(SolrException.ErrorCode.NOT_FOUND, "oai");
        });
    }

    /**
     * The dispatchers in the pool keep the consumers they were created with.
     */
    private void forgetDispatchers() throws Exception {
        KeyedObjectPool<?, ?> pool = (KeyedObjectPool<?, ?>) ReflectionTestUtils.getField(
                EventServiceFactory.getInstance().getEventService(), "dispatcherPool");
        pool.clear();
    }

    private XOAI newIndexer() throws Exception {
        XOAI indexer = new XOAI(new Context(), false, false);
        beanFactory.autowireBean(indexer);
        return indexer;
    }

    /**
     * Every import takes the newest item again, so the tested item must not be the newest one.
     */
    private void createNewerItem() throws Exception {
        context.turnOffAuthorisationSystem();
        ItemBuilder.createItem(context, context.reloadEntity(collection)).withTitle("Newer item").build();
        context.restoreAuthSystemState();
        context.commit();
    }

    private void runImport(boolean clean) throws Exception {
        XOAI indexer = new XOAI(new Context(), clean, false);
        beanFactory.autowireBean(indexer);
        indexer.index();
        beanFactory.getBean(XOAICacheService.class).deleteAll();
    }

    /**
     * Only the date changes, as if the time went on. ResourcePolicyService would also change the item.
     */
    private void setEmbargoEnd(DSpaceObject dso, LocalDate date) throws Exception {
        for (ResourcePolicy policy : authorizeService.getPoliciesActionFilter(
                context, context.reloadEntity(dso), Constants.READ)) {
            policy.setStartDate(date);
        }
        context.reloadEntity(item).setLastModified(Instant.now().minus(Duration.ofDays(20)));
        context.commit();
    }

    /**
     * Replace the access conditions of the item the way the "Access Control" tab does it.
     */
    private void changeAccess(String condition) throws Exception {
        String access = "{\"item\": {\"mode\": \"replace\", \"accessConditions\": [" + condition + "]}}";
        String response = getClient(adminToken).perform(multipart("/api/system/scripts/bulk-access-control/processes")
                        .file(new MockMultipartFile("file", "access.json", "application/json", access.getBytes()))
                        .param("properties", "[{\"name\": \"-u\", \"value\": \"" + item.getID() + "\"},"
                                + "{\"name\": \"-f\", \"value\": \"access.json\"}]"))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        ProcessBuilder.deleteProcess(read(response, "$.processId"));
    }

    private String anonymousAccess(String record) {
        return StringUtils.substringBetween(record, "<ccmm:access_rights>", "</ccmm:access_rights>");
    }

    private void deleteAnonymousRead(DSpaceObject dso) throws Exception {
        for (ResourcePolicy policy : authorizeService.getPoliciesActionFilter(context, dso, Constants.READ)) {
            getClient(adminToken).perform(delete("/api/authz/resourcepolicies/" + policy.getID()))
                    .andExpect(status().isNoContent());
        }
    }

    private String listRecords() throws Exception {
        return getClient().perform(get("/oai/request").param("verb", "ListRecords").param("metadataPrefix", "oai_dc"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private String listRecordsFrom(LocalDate date) throws Exception {
        return getClient().perform(get("/oai/request").param("verb", "ListRecords").param("metadataPrefix", "oai_dc")
                        .param("from", date.toString()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private String getRecord(String format) throws Exception {
        return getClient().perform(get("/oai/request").param("verb", "GetRecord").param("metadataPrefix", format)
                        .param("identifier", DSpaceItem.buildIdentifier(item.getHandle())))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }
}
