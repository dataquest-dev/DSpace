/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import static org.hamcrest.Matchers.is;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.ws.rs.core.MediaType;
import org.dspace.app.rest.matcher.HandleMatcher;
import org.dspace.app.rest.model.HandleRest;
import org.dspace.app.rest.model.patch.Operation;
import org.dspace.app.rest.model.patch.ReplaceOperation;
import org.dspace.app.rest.test.AbstractControllerIntegrationTest;
import org.dspace.authorize.AuthorizeException;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.content.DSpaceObject;
import org.dspace.content.Item;
import org.dspace.content.MetadataValue;
import org.dspace.content.Site;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.CollectionService;
import org.dspace.content.service.ItemService;
import org.dspace.handle.Handle;
import org.dspace.handle.PIDConfiguration;
import org.dspace.handle.service.HandleClarinService;
import org.dspace.handle.service.HandleService;
import org.dspace.services.ConfigurationService;
import org.hamcrest.Matchers;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Integration tests for the {@link org.dspace.app.rest.repository.HandleRestRepository}
 * This class will include all the tests for the logic with regard to the
 * {@link org.dspace.app.rest.repository.HandleRestRepository}
 */
public class HandleRestRepositoryIT extends AbstractControllerIntegrationTest {

    private static final String AUTHOR = "Test author name";
    private static final String HANDLES_ENDPOINT = "/api/core/handles/";
    private static final String LOCALHOST_URL = "http://localhost:4000/handle/";
    private static final String OLD_PREFIX = "123456789";
    private static final String NEW_PREFIX = "987654321";
    private static final String DOI = "https://doi.org/10.1234/abc";
    private static final String OTHER_LINK = "https://example.org/11234/1";

    private JsonNodeFactory jsonNodeFactory = new JsonNodeFactory(true);

    private Collection col;
    private Item publicItem;

    @Autowired
    private ItemService itemService;

    @Autowired
    private CollectionService collectionService;

    @Autowired
    private HandleClarinService handleClarinService;

    @Autowired
    private HandleService handleService;

    @Autowired
    private ConfigurationService configurationService;
    @Before
    public void setup() {
        context.turnOffAuthorisationSystem();
        // 1. A community-collection structure with one parent community and one collection
        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();

        col = CollectionBuilder.createCollection(context, parentCommunity).withName("Collection").build();

        // 2. Create item and add it to the collection
        publicItem = ItemBuilder.createItem(context, col)
                .withAuthor(AUTHOR)
                .build();

        context.restoreAuthSystemState();
    }

    @After
    public void restoreConfiguration() {
        configurationService.setProperty("handle.prefix", OLD_PREFIX);
        this.restoreCommunityConfiguration();
    }

    @Test
    public void findAll() throws Exception {
        Handle handle = handleClarinService.findAll(context).get(0);

        String adminToken = getAuthToken(admin.getEmail(), password);

        getClient(adminToken).perform(get("/api/core/handles")
                .param("size", String.valueOf(100)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(contentType))
                    .andExpect(jsonPath("$._embedded.handles", Matchers.hasItem(
                        HandleMatcher.matchHandle(handle)
                )))
                .andExpect(jsonPath("$._links.self.href",
                        Matchers.containsString("/api/core/handles")))
                .andExpect(jsonPath("$.page.size", is(100)));
        this.cleanHandles();
    }

    @Test
    public void findOne() throws Exception {
        Handle handle = publicItem.getHandles().get(0);

        String adminToken = getAuthToken(admin.getEmail(), password);

        getClient(adminToken).perform(get(HANDLES_ENDPOINT + handle.getID()))
                .andExpect(status().isOk())
                .andExpect(content().contentType(contentType))
                .andExpect(jsonPath("$", Matchers.is(
                        HandleMatcher.matchHandle(handle)
                )))
                .andExpect(jsonPath("$._links.self.href",
                        Matchers.containsString("/api/core/handles")));

        this.cleanHandles();
    }

    @Test
    public void findAllUnauthorized() throws Exception {
        getClient().perform(get("/api/core/handles"))
                .andExpect(status().isUnauthorized());
        this.cleanHandles();
    }

    @Test
    public void findAllForbidden() throws Exception {
        String epersonToken = getAuthToken(eperson.getEmail(), password);

        getClient(epersonToken).perform(get("/api/core/handles"))
                .andExpect(status().isForbidden());
        this.cleanHandles();
    }

    @Test
    public void findOneUnauthorized() throws Exception {
        Handle handle = publicItem.getHandles().get(0);

        getClient().perform(get(HANDLES_ENDPOINT + handle.getID()))
                .andExpect(status().isUnauthorized());
        this.cleanHandles();
    }

    @Test
    public void findOneForbidden() throws Exception {
        Handle handle = publicItem.getHandles().get(0);
        String epersonToken = getAuthToken(eperson.getEmail(), password);

        getClient(epersonToken).perform(get(HANDLES_ENDPOINT + handle.getID()))
                .andExpect(status().isForbidden());
        this.cleanHandles();
    }

    @Test
    public void deleteSuccess() throws Exception {
        Handle handle = publicItem.getHandles().get(0);

        String adminToken = getAuthToken(admin.getEmail(), password);

        getClient(adminToken).perform(get(HANDLES_ENDPOINT + handle.getID()))
                .andExpect(status().isOk());
        getClient(adminToken)
                .perform(delete(HANDLES_ENDPOINT + handle.getID()))
                .andExpect(status().isNoContent());

        getClient(adminToken).perform(get(HANDLES_ENDPOINT + handle.getID()))
                .andExpect(status().isNotFound());

        //Item handle was deleted in test
        //delete just Community and Collection
        this.cleanHandles();
    }

    @Test
    public void patchUpdateInternalHandleWithoutHandle() throws  Exception {
        // Handle: ""
        // Archive: false
        Handle handle = publicItem.getHandles().get(0);
        List<Operation> ops = new ArrayList<Operation>();
        LinkedHashMap<String, TextNode> values = new LinkedHashMap<>();
        values.put("handle", jsonNodeFactory.textNode(""));
        values.put("url", jsonNodeFactory.textNode(null));
        values.put("archive", jsonNodeFactory.textNode("false"));
        ops.add(new ReplaceOperation("/updateHandle", values));

        String patchBody = getPatchContent(ops);
        String adminToken = getAuthToken(admin.getEmail(), password);

        getClient(adminToken).perform(get(HANDLES_ENDPOINT + handle.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", Matchers.is(
                        HandleMatcher.matchHandle(handle)
                )));
        // Exception UnprocessableEntityException
        getClient(adminToken).perform(patch(HANDLES_ENDPOINT + handle.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect((status().is(422)));
        this.cleanHandles();
    }

    @Test
    public void patchUpdateInternalHandleWithoutArchive() throws  Exception {
        // Handle: 123
        // Archive: false
        Handle handle = publicItem.getHandles().get(0);
        String oldHandleStr = handle.getHandle();

        List<Operation> ops = new ArrayList<Operation>();
        LinkedHashMap<String, TextNode> values = new LinkedHashMap<>();
        values.put("handle", jsonNodeFactory.textNode("123"));
        values.put("url", jsonNodeFactory.textNode(null));
        values.put("archive", jsonNodeFactory.textNode("false"));
        ops.add(new ReplaceOperation("/updateHandle", values));

        String patchBody = getPatchContent(ops);
        String adminToken = getAuthToken(admin.getEmail(), password);

        getClient(adminToken).perform(get(HANDLES_ENDPOINT + handle.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", Matchers.is(
                        HandleMatcher.matchHandle(handle)
                )));
        getClient(adminToken).perform(patch(HANDLES_ENDPOINT + handle.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                        .andExpect(status().isOk());

        // Update item
        publicItem = itemService.find(context, publicItem.getID());
        // Control, if the handle has changed
        assertEquals(publicItem.getHandle(), "123");
        // Control, if it is internal handle
        assertNull(publicItem.getHandles().get(0).getUrl());
        //archive was false, archived handle does not exist
        assertNull(handleClarinService.findByHandle(context,oldHandleStr));
        this.cleanHandles();
    }

    @Test
    public void patchUpdateInternalHandleWithArchive() throws  Exception {
        // Handle: 123
        // Archive: true
        Handle handle = publicItem.getHandles().get(0);
        String oldHandleStr = handle.getHandle();

        List<Operation> ops = new ArrayList<Operation>();
        LinkedHashMap<String, TextNode> values = new LinkedHashMap<>();
        values.put("handle", jsonNodeFactory.textNode("123"));
        values.put("url", jsonNodeFactory.textNode(null));
        values.put("archive", jsonNodeFactory.textNode("true"));
        ops.add(new ReplaceOperation("/updateHandle", values));

        String patchBody = getPatchContent(ops);
        String adminToken = getAuthToken(admin.getEmail(), password);

        getClient(adminToken).perform(get(HANDLES_ENDPOINT + handle.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", Matchers.is(
                        HandleMatcher.matchHandle(handle)
                )));
        getClient(adminToken).perform(patch(HANDLES_ENDPOINT + handle.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

        // Update item
        publicItem = itemService.find(context, publicItem.getID());
        // Control, if the handle has changed
        assertEquals(publicItem.getHandle(), "123");
        // Control, if it is internal handle
        assertNull(publicItem.getHandles().get(0).getUrl());
        // Archive was true, archived handle exists
        assertNotNull(handleClarinService.findByHandle(context,oldHandleStr));
        // Archive was true, archived handle is external handle with correct url
        assertEquals(handleClarinService.findByHandle(context,oldHandleStr).getUrl(),
                LOCALHOST_URL + publicItem.getHandle());
        this.cleanHandles();
    }

    @Test
    public void patchUpdateExternalHandleWithoutHandle() throws  Exception {
        // Handle: ""
        // Url: www.test.com
        // Archive: false
        Handle handle = this.createExternalHandle("987");
        List<Operation> ops = new ArrayList<Operation>();
        LinkedHashMap<String, TextNode> values = new LinkedHashMap<>();
        values.put("handle", jsonNodeFactory.textNode(""));
        values.put("url", jsonNodeFactory.textNode("www.test.com"));
        values.put("archive", jsonNodeFactory.textNode("false"));
        ops.add(new ReplaceOperation("/updateHandle", values));

        String patchBody = getPatchContent(ops);
        String adminToken = getAuthToken(admin.getEmail(), password);

        getClient(adminToken).perform(get(HANDLES_ENDPOINT + handle.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", Matchers.is(
                        HandleMatcher.matchHandle(handle)
                )));
        // Exception UnprocessableEntityException
        getClient(adminToken).perform(patch(HANDLES_ENDPOINT + handle.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect((status().is(422)));

        this.cleanHandles();
    }

    @Test
    public void patchUpdateExternalHandleWithoutUrl() throws  Exception {
        // Handle: 123
        // Url: ""
        // Archive: false
        Handle handle = this.createExternalHandle("987");
        List<Operation> ops = new ArrayList<Operation>();
        LinkedHashMap<String, TextNode> values = new LinkedHashMap<>();
        values.put("handle", jsonNodeFactory.textNode("123"));
        values.put("url", jsonNodeFactory.textNode(""));
        values.put("archive", jsonNodeFactory.textNode("false"));
        ops.add(new ReplaceOperation("/updateHandle", values));

        String patchBody = getPatchContent(ops);
        String adminToken = getAuthToken(admin.getEmail(), password);

        getClient(adminToken).perform(get(HANDLES_ENDPOINT + handle.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", Matchers.is(
                        HandleMatcher.matchHandle(handle)
                )));
        // Exception UnprocessableEntityException
        getClient(adminToken).perform(patch(HANDLES_ENDPOINT + handle.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                        .andExpect((status().is(422)));

        this.cleanHandles();
    }

    @Test
    public void patchUpdateExternalHandleWithoutArchive() throws  Exception {
        // Handle: 123
        // Url: www.test.com
        // Archive: false

        Handle handle = this.createExternalHandle("987");
        String oldHandleStr = handle.getHandle();
        List<Operation> ops = new ArrayList<Operation>();
        LinkedHashMap<String, TextNode> values = new LinkedHashMap<>();
        values.put("handle", jsonNodeFactory.textNode("123"));
        values.put("url", jsonNodeFactory.textNode("www.test.com"));
        values.put("archive", jsonNodeFactory.textNode("false"));
        ops.add(new ReplaceOperation("/updateHandle", values));

        String patchBody = getPatchContent(ops);
        String adminToken = getAuthToken(admin.getEmail(), password);

        getClient(adminToken).perform(get(HANDLES_ENDPOINT + handle.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", Matchers.is(
                        HandleMatcher.matchHandle(handle)
                )));
        getClient(adminToken).perform(patch(HANDLES_ENDPOINT + handle.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

        // Control, if the handle has changed
        assertNotNull(handleClarinService.findByHandle(context, "123"));
        assertEquals(handleClarinService.findByHandle(context, "123").getUrl(), "www.test.com");
        //archive was false, archived handle does not exist
        assertNull(handleClarinService.findByHandle(context,oldHandleStr));
        this.cleanHandles();
    }

    @Test
    public void patchUpdateExternalHandleWithArchive() throws  Exception {
        // Handle: 123
        // Url: www.test.com
        // Archive: true
        Handle handle = this.createExternalHandle("987");
        String oldHandleStr = handle.getHandle();
        List<Operation> ops = new ArrayList<Operation>();
        LinkedHashMap<String, TextNode> values = new LinkedHashMap<>();
        values.put("handle", jsonNodeFactory.textNode("123"));
        values.put("url", jsonNodeFactory.textNode("www.test.com"));
        values.put("archive", jsonNodeFactory.textNode("true"));
        ops.add(new ReplaceOperation("/updateHandle", values));

        String patchBody = getPatchContent(ops);
        String adminToken = getAuthToken(admin.getEmail(), password);

        getClient(adminToken).perform(get(HANDLES_ENDPOINT + handle.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", Matchers.is(
                        HandleMatcher.matchHandle(handle)
                )));
        getClient(adminToken).perform(patch(HANDLES_ENDPOINT + handle.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

        // Control, if the handle has changed
        assertNotNull(handleClarinService.findByHandle(context, "123"));
        assertEquals(handleClarinService.findByHandle(context, "123").getUrl(), "www.test.com");
        // Archive was true
        // Archived handle exists
        assertNotNull(handleClarinService.findByHandle(context,oldHandleStr));
        // Archived handle is external handle with correct url
        assertEquals(handleClarinService.findByHandle(context,oldHandleStr).getUrl(), "www.test.com");
        this.cleanHandles();
    }

    @Test
    public void patchSetPrefixBySamePrefix() throws  Exception {
        Handle handle = publicItem.getHandles().get(0);
        List<Operation> ops = new ArrayList<Operation>();
        LinkedHashMap<String, TextNode> values = new LinkedHashMap<>();
        values.put("oldPrefix", jsonNodeFactory.textNode("123456789"));
        values.put("newPrefix", jsonNodeFactory.textNode("123456789"));
        values.put("archive", jsonNodeFactory.textNode("false"));
        ops.add(new ReplaceOperation("/setPrefix", values));

        String patchBody = getPatchContent(ops);
        String adminToken = getAuthToken(admin.getEmail(), password);

        // Set prefix
        // Exception
        getClient(adminToken).perform(patch(HANDLES_ENDPOINT + handle.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().is(422));
        this.cleanHandles();
    }

    @Test
    public void patchSetPrefixWithoutPrefix() throws  Exception {
        Handle handle = publicItem.getHandles().get(0);
        List<Operation> ops = new ArrayList<Operation>();
        LinkedHashMap<String, TextNode> values = new LinkedHashMap<>();
        values.put("oldPrefix", jsonNodeFactory.textNode("123456789"));
        values.put("newPrefix", jsonNodeFactory.textNode(""));
        values.put("archive", jsonNodeFactory.textNode("false"));
        ops.add(new ReplaceOperation("/setPrefix", values));

        String patchBody = getPatchContent(ops);
        String adminToken = getAuthToken(admin.getEmail(), password);

        // Set prefix
        //exception UnprocessableEntityException
        getClient(adminToken).perform(patch(HANDLES_ENDPOINT + handle.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().is(422));
        this.cleanHandles();
    }

    @Test
    public void patchSetPrefixWithoutArchive() throws  Exception {
        Handle internalHandle = publicItem.getHandles().get(0);
        Handle externalHandle = this.createExternalHandle("987");
        this.configurePrefixes(NEW_PREFIX, NEW_PREFIX);

        List<Operation> ops = new ArrayList<Operation>();
        LinkedHashMap<String, TextNode> values = new LinkedHashMap<>();
        values.put("oldPrefix", jsonNodeFactory.textNode("123456789"));
        values.put("newPrefix", jsonNodeFactory.textNode("987654321"));
        values.put("archive", jsonNodeFactory.textNode("false"));
        ops.add(new ReplaceOperation("/setPrefix", values));

        String patchBody = getPatchContent(ops);
        String adminToken = getAuthToken(admin.getEmail(), password);

        // Set prefix
        getClient(adminToken).perform(patch(HANDLES_ENDPOINT + internalHandle.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

        // Control of changed prefix
        assertEquals(handleService.getPrefix(), "987654321");

        // Update item
        publicItem = itemService.find(context, publicItem.getID());
        // Control, if the prefix has changed
        assertEquals(publicItem.getHandle().split("/")[0], "987654321");
        getClient(adminToken).perform(get(HANDLES_ENDPOINT + publicItem.getHandles().get(0).getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", Matchers.is(
                        HandleMatcher.matchHandle(publicItem.getHandles().get(0))
                )));
        // Update column
        col = collectionService.find(context, col.getID());
        // Control, if the prefix has changed
        assertEquals(col.getHandle().split("/")[0], "987654321");
        getClient(adminToken).perform(get(HANDLES_ENDPOINT + col.getHandles().get(0).getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", Matchers.is(
                        HandleMatcher.matchHandle(col.getHandles().get(0)))
                ));

        // Update external handle
        // Prefix of external handle was not equal with old prefix, handle was not changed
        externalHandle = handleClarinService.findByID(context, externalHandle.getID());
        assertNotEquals(externalHandle.getHandle().split("/")[0],"987654321");

        // Archive was false
        assertNull(handleClarinService.findByHandle(context, "123456789/" + publicItem.getHandle().split("/")[1]));
        assertNull(handleClarinService.findByHandle(context, "123456789/" + col.getHandle().split("/")[1]));

        // Create new item with new prefix
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).build();
        Collection col2 =  CollectionBuilder.createCollection(context, community).build();

        // Set property in the cfg
        String specificCommunityHandleDef = "community=" + community.getID() + ",prefix=987654321," +
                "type=local,canonical_prefix=http://hdl.handle.net/";
        configurationService.setProperty("lr.pid.community.configurations", specificCommunityHandleDef);

        // Reload the set property in the hash map.
        PIDConfiguration pidConfiguration = PIDConfiguration.getInstance();
        pidConfiguration.reloadPidCommunityConfigurations();

        Item newItem = ItemBuilder.createItem(context, col2)
                .withAuthor(AUTHOR)
                .build();
        context.restoreAuthSystemState();
        // Control of prefix in new item
        assertEquals(newItem.getHandle().split("/")[0], "987654321");

        this.cleanHandles();
        this.restoreCommunityConfiguration();
    }

    @Test
    public void patchSetPrefixWithArchive() throws  Exception {
        Handle handle = publicItem.getHandles().get(0);
        // External handle without current prefix
        Handle externalHandle1 = this.createExternalHandle("987");
        //External handle with current prefix
        Handle externalHandle2 = this.createExternalHandle("123456789/100");
        this.configurePrefixes(NEW_PREFIX, NEW_PREFIX);
        List<Operation> ops = new ArrayList<Operation>();
        LinkedHashMap<String, TextNode> values = new LinkedHashMap<>();
        values.put("oldPrefix", jsonNodeFactory.textNode("123456789"));
        values.put("newPrefix", jsonNodeFactory.textNode("987654321"));
        values.put("archive", jsonNodeFactory.textNode("true"));
        ops.add(new ReplaceOperation("/setPrefix", values));

        String patchBody = getPatchContent(ops);
        String adminToken = getAuthToken(admin.getEmail(), password);

        // Set prefix
        getClient(adminToken).perform(patch(HANDLES_ENDPOINT + handle.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

        // Changed prefix
        assertEquals(handleService.getPrefix(), "987654321");

        // Update item
        publicItem = itemService.find(context, publicItem.getID());
        //Control, if prefix has changed
        assertEquals(publicItem.getHandle().split("/")[0], "987654321");
        getClient(adminToken).perform(get(HANDLES_ENDPOINT + publicItem.getHandles().get(0).getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", Matchers.is(
                        HandleMatcher.matchHandle(publicItem.getHandles().get(0))
                )));
        // Update column
        col = collectionService.find(context, col.getID());
        //Control, if prefix has changed
        assertEquals(col.getHandle().split("/")[0], "987654321");
        getClient(adminToken).perform(get(HANDLES_ENDPOINT + col.getHandles().get(0).getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", Matchers.is(
                        HandleMatcher.matchHandle(col.getHandles().get(0)))
                ));

        // Update external handles
        externalHandle1 = handleClarinService.findByID(context, externalHandle1.getID());
        externalHandle2 = handleClarinService.findByID(context, externalHandle2.getID());
        // Control, if prefix has changed
        assertNotEquals(externalHandle1.getHandle().split("/")[0],"987654321");
        assertEquals(externalHandle2.getHandle().split("/")[0],"987654321");

        // Create new item
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).build();
        Collection col2 =  CollectionBuilder.createCollection(context, community).build();
        // Set property in the cfg
        String specificCommunityHandleDef = "community=" + community.getID() + ",prefix=987654321," +
                "type=local,canonical_prefix=http://hdl.handle.net/";
        configurationService.setProperty("lr.pid.community.configurations", specificCommunityHandleDef);

        // Reload the set property in the hash map.
        PIDConfiguration pidConfiguration = PIDConfiguration.getInstance();
        pidConfiguration.reloadPidCommunityConfigurations();
        Item newItem = ItemBuilder.createItem(context, col2)
                .withAuthor(AUTHOR)
                .build();
        context.restoreAuthSystemState();
        //Control of handle prefix
        assertEquals(newItem.getHandle().split("/")[0], "987654321");

        // Archive was true
        Handle archivedItem = handleClarinService.findByHandle(context, "123456789/" +
                publicItem.getHandle().split("/")[1]);
        Handle archivedCol = handleClarinService.findByHandle(context, "123456789/" + col.getHandle().split("/")[1]);
        Handle archivedExternalHandle2 = handleClarinService.findByHandle(context, "123456789/" +
                externalHandle2.getHandle().split("/")[1]);
        //Control, if archived handle exist
        assertNotNull(archivedItem);
        assertNotNull(archivedCol);
        assertNotNull(archivedExternalHandle2);
        // Control of archived handle url
        assertEquals(archivedItem.getUrl(), LOCALHOST_URL + publicItem.getHandle());
        assertEquals(archivedCol.getUrl(), LOCALHOST_URL + col.getHandle());
        assertNotEquals(archivedExternalHandle2.getUrl(), LOCALHOST_URL + externalHandle2.getHandle());
        assertEquals(archivedExternalHandle2.getUrl(), externalHandle2.getUrl());

        this.cleanHandles();
        this.restoreCommunityConfiguration();
    }

    @Test
    public void patchUpdateHandleReplacesOnlyItsLink() throws Exception {
        this.addIdentifiers(publicItem);
        String oldLink = LOCALHOST_URL + publicItem.getHandle();

        this.patchHandle(publicItem, "/updateHandle", Map.of("handle", "123/a", "url", "null", "archive", "true"))
            .andExpect(status().isOk());

        assertEquals(List.of(DOI, LOCALHOST_URL + "123/a", OTHER_LINK), this.getIdentifiers(publicItem, "uri"));
        assertEquals(List.of(oldLink), this.getIdentifiers(publicItem, "other"));
        this.cleanHandles();
    }

    @Test
    public void patchUpdateHandleReplacesLinkWithHdlScheme() throws Exception {
        this.setUriLinks(publicItem, "hdl:" + publicItem.getHandle());

        this.patchHandle(publicItem, "/updateHandle", Map.of("handle", "123/a", "url", "null", "archive", "false"))
            .andExpect(status().isOk());

        assertEquals(List.of(LOCALHOST_URL + "123/a"), this.getIdentifiers(publicItem, "uri"));
        this.cleanHandles();
    }

    @Test
    public void patchUpdateHandleLeavesOtherIdentifiersWithTheSameEnd() throws Exception {
        String handle = publicItem.getHandle();
        String otherSite = "https://example.org/" + handle;
        String otherScheme = "urn:example:" + handle;
        this.setUriLinks(publicItem, otherSite, LOCALHOST_URL + handle, otherScheme);

        this.patchHandle(publicItem, "/updateHandle", Map.of("handle", "123/a", "url", "null", "archive", "false"))
            .andExpect(status().isOk());

        assertEquals(List.of(otherSite, LOCALHOST_URL + "123/a", otherScheme),
            this.getIdentifiers(publicItem, "uri"));
        this.cleanHandles();
    }

    @Test
    public void patchUpdateHandleReplacesEveryFormOfItsLink() throws Exception {
        context.turnOffAuthorisationSystem();
        handleClarinService.update(context, publicItem.getHandles().get(0), "12.3/Ab", null);
        context.restoreAuthSystemState();
        String resolver = "http://hdl.handle.net/";
        String otherHandle = resolver + "12.3/Abc";
        String otherPrefix = resolver + "1203/Ab";
        this.setUriLinks(publicItem, "https://hdl.handle.net/12.3/aB", resolver + "12.3/Ab?locatt=view:cs",
            "info:hdl/12.3/Ab@format=cmdi", "http://old.example.org/xmlui/handle/12.3/Ab", otherHandle, otherPrefix);

        this.patchHandle(publicItem, "/updateHandle", Map.of("handle", "123/x", "url", "null", "archive", "false"))
            .andExpect(status().isOk());

        String newLink = LOCALHOST_URL + "123/x";
        assertEquals(List.of(newLink, newLink + "?locatt=view:cs", newLink + "@format=cmdi", newLink, otherHandle,
            otherPrefix), this.getIdentifiers(publicItem, "uri"));
        this.cleanHandles();
    }

    @Test
    public void patchUpdateHandleAddsMissingLink() throws Exception {
        this.setUriLinks(publicItem, DOI);

        this.patchHandle(publicItem, "/updateHandle", Map.of("handle", "123/a", "url", "null", "archive", "true"))
            .andExpect(status().isOk());

        assertEquals(List.of(DOI, LOCALHOST_URL + "123/a"), this.getIdentifiers(publicItem, "uri"));
        assertEquals(List.of(), this.getIdentifiers(publicItem, "other"));
        this.cleanHandles();
    }

    @Test
    public void patchUpdateHandleWithoutChangeKeepsMetadata() throws Exception {
        this.addIdentifiers(publicItem);
        String handle = publicItem.getHandle();

        this.patchHandle(publicItem, "/updateHandle", Map.of("handle", handle, "url", "null", "archive", "true"))
            .andExpect(status().isOk());

        assertEquals(List.of(DOI, LOCALHOST_URL + handle, OTHER_LINK), this.getIdentifiers(publicItem, "uri"));
        assertEquals(List.of(), this.getIdentifiers(publicItem, "other"));
        this.cleanHandles();
    }

    @Test
    public void patchSetPrefixReplacesOnlyLinksOfHandles() throws Exception {
        this.addIdentifiers(publicItem);
        Map<DSpaceObject, String> suffixes = new LinkedHashMap<>();
        for (DSpaceObject dso : List.of(publicItem, col, parentCommunity)) {
            suffixes.put(dso, dso.getHandle().substring(OLD_PREFIX.length()));
        }
        this.configurePrefixes(NEW_PREFIX, NEW_PREFIX);

        this.patchPrefix(OLD_PREFIX, NEW_PREFIX, "true").andExpect(status().isOk());

        assertEquals(List.of(DOI, LOCALHOST_URL + NEW_PREFIX + suffixes.get(publicItem), OTHER_LINK),
            this.getIdentifiers(publicItem, "uri"));
        for (DSpaceObject dso : List.of(col, parentCommunity)) {
            assertEquals(List.of(LOCALHOST_URL + NEW_PREFIX + suffixes.get(dso)), this.getIdentifiers(dso, "uri"));
        }
        for (DSpaceObject dso : suffixes.keySet()) {
            assertEquals(List.of(LOCALHOST_URL + OLD_PREFIX + suffixes.get(dso)), this.getIdentifiers(dso, "other"));
        }
        Site site = ContentServiceFactory.getInstance().getSiteService().findSite(context);
        assertEquals(NEW_PREFIX + "/0", site.getHandle());
        assertEquals(List.of(), this.getIdentifiers(site, "uri"));
        this.cleanHandles();
    }

    @Test
    public void patchSetPrefixAgainLeavesArchivedHandles() throws Exception {
        String suffix = publicItem.getHandle().substring(OLD_PREFIX.length());
        this.configurePrefixes(NEW_PREFIX, NEW_PREFIX);
        this.patchPrefix(OLD_PREFIX, NEW_PREFIX, "true").andExpect(status().isOk());
        Handle added = this.createExternalHandle(OLD_PREFIX + "/added");

        this.patchPrefix(OLD_PREFIX, NEW_PREFIX, "true").andExpect(status().isOk());

        assertEquals(NEW_PREFIX + "/added", handleClarinService.findByID(context, added.getID()).getHandle());
        assertEquals(LOCALHOST_URL + NEW_PREFIX + suffix,
            handleClarinService.findByHandle(context, OLD_PREFIX + suffix).getUrl());

        this.patchPrefix(OLD_PREFIX, NEW_PREFIX, "true")
            .andExpect(status().is(422))
            .andExpect(status().reason("The prefix was not changed. There is no handle with the prefix " +
                OLD_PREFIX + " to change."));
        this.cleanHandles();
    }

    @Test
    public void patchSetPrefixLeavesHandleThatDiffersFromNewOneOnlyByCase() throws Exception {
        Handle handle = this.createExternalHandle(OLD_PREFIX + "/corpus");
        this.createExternalHandle(NEW_PREFIX + "/Corpus");
        this.configurePrefixes(NEW_PREFIX, NEW_PREFIX);

        this.patchPrefix(OLD_PREFIX, NEW_PREFIX, "false").andExpect(status().isOk());

        assertEquals(OLD_PREFIX + "/corpus", handleClarinService.findByID(context, handle.getID()).getHandle());
        this.cleanHandles();
    }

    @Test
    public void patchSetPrefixIsRefusedWhenNewHandleIsArchived() throws Exception {
        String suffix = publicItem.getHandle().substring(OLD_PREFIX.length());
        this.createExternalHandle(NEW_PREFIX + suffix);
        this.configurePrefixes(NEW_PREFIX, NEW_PREFIX);

        this.patchPrefix(OLD_PREFIX, NEW_PREFIX, "false")
            .andExpect(status().is(422))
            .andExpect(status().reason("The prefix was not changed. The handle " + NEW_PREFIX + suffix +
                " already exists."));

        assertEquals(OLD_PREFIX + suffix, itemService.find(context, publicItem.getID()).getHandle());
        assertEquals(OLD_PREFIX, collectionService.find(context, col.getID()).getHandle().split("/")[0]);
        this.cleanHandles();
    }

    @Test
    public void patchSetPrefixKeepsWholeSuffix() throws Exception {
        Handle handle = this.createExternalHandle(OLD_PREFIX + "/a/b");
        this.configurePrefixes(NEW_PREFIX, NEW_PREFIX);

        this.patchPrefix(OLD_PREFIX, NEW_PREFIX, "false").andExpect(status().isOk());

        assertEquals(NEW_PREFIX + "/a/b", handleClarinService.findByID(context, handle.getID()).getHandle());
        this.cleanHandles();
    }

    @Test
    public void patchSetPrefixIsRefusedWithOldPrefixInConfiguration() throws Exception {
        this.assertPrefixIsNotConfigured(OLD_PREFIX, OLD_PREFIX);
        this.assertPrefixIsNotConfigured(NEW_PREFIX, OLD_PREFIX);
        this.assertPrefixIsNotConfigured(OLD_PREFIX, NEW_PREFIX);
        this.cleanHandles();
    }

    @Test
    public void patchSetPrefixIsRefusedForPrefixWithSlash() throws Exception {
        Handle handle = this.createExternalHandle(OLD_PREFIX + "/a/b");
        this.configurePrefixes(NEW_PREFIX, OLD_PREFIX);

        this.patchPrefix(OLD_PREFIX + "/a", NEW_PREFIX, "false")
            .andExpect(status().is(422))
            .andExpect(status().reason("The prefix was not changed. There is no handle with the prefix " +
                OLD_PREFIX + "/a to change."));

        assertEquals(OLD_PREFIX + "/a/b", handleClarinService.findByID(context, handle.getID()).getHandle());
        this.cleanHandles();
    }

    @Test
    public void patchSetPrefixIsRefusedWithoutNewPrefixInConfiguration() throws Exception {
        String handle = publicItem.getHandle();
        this.configurePrefixes("11234", "11372");

        this.patchPrefix(OLD_PREFIX, NEW_PREFIX, "true")
            .andExpect(status().is(422))
            .andExpect(status().reason("The prefix was not changed. " + NEW_PREFIX + " is not in handle.prefix " +
                "or in lr.pid.community.configurations in local.cfg."));

        assertEquals(handle, itemService.find(context, publicItem.getID()).getHandle());
        this.cleanHandles();
    }

    @Test
    public void patchSetPrefixIsNotRefusedBecauseOfOtherPrefixes() throws Exception {
        String suffix = publicItem.getHandle().substring(OLD_PREFIX.length());
        this.configurePrefixes("11234", "11372", NEW_PREFIX);

        this.patchPrefix(OLD_PREFIX, NEW_PREFIX, "false").andExpect(status().isOk());

        assertEquals(NEW_PREFIX + suffix, itemService.find(context, publicItem.getID()).getHandle());
        this.cleanHandles();
    }

    @Test
    public void patchSetPrefixIsRefusedForEpicPrefix() throws Exception {
        String handle = publicItem.getHandle();
        this.configurePrefixes("11234", "11372");
        for (String epicPrefix : List.of(OLD_PREFIX, NEW_PREFIX)) {
            configurationService.setProperty("lr.pid.community.configurations",
                "community=*, prefix=" + epicPrefix + ", type=epic, canonical_prefix=http://hdl.handle.net/");
            PIDConfiguration.getInstance().reloadPidCommunityConfigurations();

            this.patchPrefix(OLD_PREFIX, NEW_PREFIX, "false")
                .andExpect(status().is(422))
                .andExpect(status().reason("The prefix was not changed. " + epicPrefix + " is an ePIC prefix, " +
                    "its handles are registered in the ePIC service."));

            assertEquals(handle, itemService.find(context, publicItem.getID()).getHandle());
        }
        this.cleanHandles();
    }

    @Test
    public void patchSetPrefixIsRefusedForUnknownOldPrefix() throws Exception {
        this.configurePrefixes(NEW_PREFIX, NEW_PREFIX);

        this.patchPrefix("12345", NEW_PREFIX, "false")
            .andExpect(status().is(422))
            .andExpect(status().reason("The prefix was not changed. There is no handle with the prefix 12345 " +
                "to change."));
        this.cleanHandles();
    }

    @Test
    public void newObjectsGetNewPrefixAfterPrefixIsChanged() throws Exception {
        this.configurePrefixes(NEW_PREFIX, NEW_PREFIX);
        this.patchPrefix(OLD_PREFIX, NEW_PREFIX, "false").andExpect(status().isOk());

        context.turnOffAuthorisationSystem();
        Collection newCollection = CollectionBuilder.createCollection(context, parentCommunity).build();
        Item newItem = ItemBuilder.createItem(context, newCollection).build();
        context.restoreAuthSystemState();

        assertEquals(NEW_PREFIX, newCollection.getHandle().split("/")[0]);
        assertEquals(NEW_PREFIX, newItem.getHandle().split("/")[0]);
        this.cleanHandles();
    }

    private void assertPrefixIsNotConfigured(String handlePrefix, String communityPrefix) throws Exception {
        String handle = publicItem.getHandle();
        this.configurePrefixes(handlePrefix, communityPrefix);

        this.patchPrefix(OLD_PREFIX, NEW_PREFIX, "true")
            .andExpect(status().is(422))
            .andExpect(status().reason("The prefix was not changed. In local.cfg replace " + OLD_PREFIX + " with " +
                NEW_PREFIX + " in handle.prefix and lr.pid.community.configurations, restart the server and " +
                "try again."));

        assertEquals(handle, itemService.find(context, publicItem.getID()).getHandle());
        assertEquals(List.of(LOCALHOST_URL + handle), this.getIdentifiers(publicItem, "uri"));
        assertEquals(handlePrefix, handleService.getPrefix());
    }

    /**
     * The configuration after a restart of the server. The first community prefix is for all communities.
     */
    private void configurePrefixes(String handlePrefix, String... communityPrefixes) {
        List<String> communityConfigurations = new ArrayList<>();
        for (String prefix : communityPrefixes) {
            String community = communityConfigurations.isEmpty() ? "*" : parentCommunity.getID().toString();
            communityConfigurations.add("community=" + community + ", prefix=" + prefix +
                ", type=local, canonical_prefix=http://hdl.handle.net/");
        }
        configurationService.setProperty("handle.prefix", handlePrefix);
        configurationService.setProperty("lr.pid.community.configurations", communityConfigurations);
        PIDConfiguration.getInstance().reloadPidCommunityConfigurations();
    }

    private ResultActions patchPrefix(String oldPrefix, String newPrefix, String archive) throws Exception {
        return this.patchHandle(publicItem, "/setPrefix",
            Map.of("oldPrefix", oldPrefix, "newPrefix", newPrefix, "archive", archive));
    }

    private ResultActions patchHandle(DSpaceObject dso, String path, Map<String, String> values) throws Exception {
        Map<String, TextNode> nodes = new LinkedHashMap<>();
        values.forEach((key, value) -> nodes.put(key, jsonNodeFactory.textNode(value)));
        return getClient(getAuthToken(admin.getEmail(), password))
            .perform(patch(HANDLES_ENDPOINT + dso.getHandles().get(0).getID())
                .content(getPatchContent(List.of(new ReplaceOperation(path, nodes))))
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON));
    }

    /**
     * Put the link of the handle between two other identifiers.
     */
    private void addIdentifiers(Item item) throws Exception {
        this.setUriLinks(item, DOI, LOCALHOST_URL + item.getHandle(), OTHER_LINK);
    }

    private void setUriLinks(Item item, String... links) throws Exception {
        context.turnOffAuthorisationSystem();
        itemService.clearMetadata(context, item, "dc", "identifier", "uri", Item.ANY);
        itemService.addMetadata(context, item, "dc", "identifier", "uri", null, List.of(links));
        itemService.update(context, item);
        context.commit();
        context.restoreAuthSystemState();
    }

    private List<String> getIdentifiers(DSpaceObject dso, String qualifier) throws SQLException {
        DSpaceObject reloaded = context.reloadEntity(dso);
        return ContentServiceFactory.getInstance().getDSpaceObjectService(reloaded)
            .getMetadata(reloaded, "dc", "identifier", qualifier, Item.ANY)
            .stream().map(MetadataValue::getValue).collect(Collectors.toList());
    }

    // Clean handles of all created handles (items, cmmunity, collection, archived handles, external handles...)
    // Lost DSpaceObject (dso is null) and it throws error in the HandleConverter
    private void
    cleanHandles() throws SQLException, AuthorizeException {
        context.turnOffAuthorisationSystem();
        List<Handle> handles = handleClarinService.findAll(context);
        for (Handle handle: handles) {
            // Do not remove Site handle because it is missing in other tests e.g. CurationScriptIT
            if (handle.getHandle().endsWith("/0")) {
                continue;
            }
            handleClarinService.delete(context, handle);
        }
        context.restoreAuthSystemState();
    }

    // Create external handle
    private Handle createExternalHandle(String strHandle) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        HandleRest handleRest = new HandleRest();
        handleRest.setHandle(strHandle);
        handleRest.setUrl("www.externalHandle.com");
        Integer handleId = null;
        String adminToken = getAuthToken(admin.getEmail(), password);
        MvcResult mvcResult = getClient(adminToken).perform(post(HANDLES_ENDPOINT)
                        .content(mapper.writeValueAsBytes(handleRest))
                        .contentType(contentType))
                .andExpect(status().isCreated())
                .andReturn();

        String content = mvcResult.getResponse().getContentAsString();
        Map<String, Object> map = mapper.readValue(content, Map.class);
        handleId = Integer.valueOf(String.valueOf(map.get("id")));
        //find created handle
        Handle handle = handleClarinService.findByID(context, handleId);
        return handle;
    }

    private void restoreCommunityConfiguration() {
        context.turnOffAuthorisationSystem();
        // Set property in the cfg
        String allCommunityHandleDef = "community=*, prefix=123456789, " +
                "type=local, canonical_prefix=http://hdl.handle.net/, subprefix=2";
        String specificCommunityHandleDef = "community=09f09b11-cba1-4c43-9e01-29fe919991ab, prefix=123456789, " +
                "type=local, canonical_prefix=http://hdl.handle.net/, subprefix=2";
        ArrayList<String> configArrayCommunityConfig = new ArrayList<>(2);
        configArrayCommunityConfig.add(allCommunityHandleDef);
        configArrayCommunityConfig.add(specificCommunityHandleDef);
        configurationService.setProperty("lr.pid.community.configurations", configArrayCommunityConfig);

        // Reload the set property in the hash map.
        PIDConfiguration pidConfiguration = PIDConfiguration.getInstance();
        pidConfiguration.reloadPidCommunityConfigurations();
        context.restoreAuthSystemState();
    }
}