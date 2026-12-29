/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import static org.dspace.content.clarin.ClarinLicense.Confirmation.ASK_ALWAYS;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.ws.rs.core.MediaType;
import org.apache.commons.io.IOUtils;
import org.dspace.app.rest.model.patch.AddOperation;
import org.dspace.app.rest.model.patch.MoveOperation;
import org.dspace.app.rest.model.patch.Operation;
import org.dspace.app.rest.model.patch.RemoveOperation;
import org.dspace.app.rest.model.patch.ReplaceOperation;
import org.dspace.app.rest.test.AbstractControllerIntegrationTest;
import org.dspace.builder.BitstreamBuilder;
import org.dspace.builder.ClaimedTaskBuilder;
import org.dspace.builder.ClarinLicenseBuilder;
import org.dspace.builder.ClarinLicenseLabelBuilder;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.EPersonBuilder;
import org.dspace.builder.GroupBuilder;
import org.dspace.builder.WorkspaceItemBuilder;
import org.dspace.content.Bitstream;
import org.dspace.content.Collection;
import org.dspace.content.Item;
import org.dspace.content.WorkspaceItem;
import org.dspace.content.clarin.ClarinLicense;
import org.dspace.content.clarin.ClarinLicenseLabel;
import org.dspace.content.service.ItemService;
import org.dspace.content.service.clarin.ClarinLicenseLabelService;
import org.dspace.content.service.clarin.ClarinLicenseResourceMappingService;
import org.dspace.content.service.clarin.ClarinLicenseService;
import org.dspace.core.Constants;
import org.dspace.eperson.EPerson;
import org.dspace.eperson.Group;
import org.dspace.xmlworkflow.storedcomponents.ClaimedTask;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Changes of the uploaded files of a submission, whose CMDI files are in the METADATA bundle.
 */
public class SubmissionUploadedFilesIT extends AbstractControllerIntegrationTest {

    private static final String FILES = "/sections/upload/files/";
    private static final String LAST_FILE = FILES + "2";
    private static final String HAS_CMDI = "/sections/traditionalpageone/local.hasCMDI";
    private static final String DESCRIPTIONS = "$.sections.upload.files[%d].metadata['dc.description'][*].value";
    private static final String CONDITIONS = "$.sections.upload.files[%d].accessConditions[*].name";

    @Autowired
    private ClarinLicenseService clarinLicenseService;
    @Autowired
    private ClarinLicenseLabelService clarinLicenseLabelService;
    @Autowired
    private ClarinLicenseResourceMappingService clarinLicenseResourceMappingService;

    @Autowired
    private ItemService itemService;

    private Collection collection;

    @Before
    public void setUpCollection() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context).withName("Parent Community").build();
        collection = CollectionBuilder.createCollection(context, parentCommunity).withName("Collection")
                .withWorkflowGroup(2, eperson).build();
        context.restoreAuthSystemState();
    }

    @Test
    public void removesTheChosenCmdiFile() throws Exception {
        WorkspaceItem witem = createSubmissionWithTwoCmdiFiles();

        patchAsSubmitter(witem, new RemoveOperation(FILES + "1")).andExpect(status().isOk());

        assertFiles(witem, "data.zip", "b.cmdi");
    }

    @Test
    public void removesTheOnlyCmdiFile() throws Exception {
        WorkspaceItem witem = createSubmission("true");
        createFile(witem.getItem(), "data.zip", Constants.CONTENT_BUNDLE_NAME);
        createFile(witem.getItem(), "a.cmdi", Constants.METADATA_BUNDLE_NAME);

        patchAsSubmitter(witem, new RemoveOperation(FILES + "1")).andExpect(status().isOk());

        assertFiles(witem, "data.zip");
    }

    @Test
    public void refusesToRemoveAFileThatDoesNotExist() throws Exception {
        WorkspaceItem witem = createSubmissionWithTwoCmdiFiles();

        patchAsSubmitter(witem, new RemoveOperation(FILES + "3")).andExpect(status().isUnprocessableEntity());

        assertFiles(witem, "data.zip", "a.cmdi", "b.cmdi");
    }

    @Test
    public void renamesTheChosenCmdiFile() throws Exception {
        WorkspaceItem witem = createSubmissionWithTwoCmdiFiles();

        patchAsSubmitter(witem, new ReplaceOperation(LAST_FILE + "/metadata/dc.title/0", Map.of("value", "new.cmdi")))
                .andExpect(status().isOk());

        assertFiles(witem, "data.zip", "a.cmdi", "new.cmdi");
    }

    @Test
    public void removesTheChosenFileAfterAnotherOneIsRenamedToCmdi() throws Exception {
        WorkspaceItem witem = createSubmission("true");
        createFile(witem.getItem(), "metadata.xml", Constants.CONTENT_BUNDLE_NAME);
        createFile(witem.getItem(), "data.zip", Constants.CONTENT_BUNDLE_NAME);

        patchAsSubmitter(witem, new ReplaceOperation(FILES + "0/metadata/dc.title/0",
                Map.of("value", "metadata.cmdi"))).andExpect(status().isOk());
        assertFiles(witem, "metadata.cmdi", "data.zip");

        patchAsSubmitter(witem, new RemoveOperation(FILES + "1")).andExpect(status().isOk());
        assertFiles(witem, "metadata.cmdi");
    }

    @Test
    public void addsADescriptionToTheChosenCmdiFile() throws Exception {
        WorkspaceItem witem = createSubmissionWithTwoCmdiFiles();

        patchAsSubmitter(witem, new AddOperation(LAST_FILE + "/metadata/dc.description",
                List.of(Map.of("value", "new")))).andExpect(status().isOk());

        assertDescriptionsOfTheLastFile(witem, "new");
    }

    @Test
    public void movesADescriptionOfTheChosenCmdiFile() throws Exception {
        WorkspaceItem witem = createSubmissionWithTwoCmdiFiles();

        patchAsSubmitter(witem, new MoveOperation(LAST_FILE + "/metadata/dc.description/0",
                LAST_FILE + "/metadata/dc.description/1")).andExpect(status().isOk());

        assertDescriptionsOfTheLastFile(witem, "second", "first");
    }

    @Test
    public void removesADescriptionOfTheChosenCmdiFile() throws Exception {
        WorkspaceItem witem = createSubmissionWithTwoCmdiFiles();

        patchAsSubmitter(witem, new RemoveOperation(LAST_FILE + "/metadata/dc.description/0"))
                .andExpect(status().isOk());

        assertDescriptionsOfTheLastFile(witem, "second");
    }

    @Test
    public void changesTheAccessToTheChosenCmdiFile() throws Exception {
        WorkspaceItem witem = createSubmissionWithTwoCmdiFiles();

        patchAsSubmitter(witem, new AddOperation(LAST_FILE + "/accessConditions/-", Map.of("name", "openaccess")))
                .andExpect(status().isOk())
                .andExpect(jsonPath(CONDITIONS, 0).value(empty()))
                .andExpect(jsonPath(CONDITIONS, 1).value(empty()))
                .andExpect(jsonPath(CONDITIONS, 2).value(contains("openaccess")));

        patchAsSubmitter(witem, new RemoveOperation(LAST_FILE + "/accessConditions")).andExpect(status().isOk());
        getSubmission(witem).andExpect(jsonPath(CONDITIONS, 2).value(empty()));
    }

    @Test
    public void replacesTheAccessToTheChosenCmdiFile() throws Exception {
        WorkspaceItem witem = createSubmissionWithTwoCmdiFiles();

        patchAsSubmitter(witem, new ReplaceOperation(LAST_FILE + "/accessConditions/0", Map.of("name", "openaccess")))
                .andExpect(status().isOk())
                .andExpect(jsonPath(CONDITIONS, 0).value(empty()))
                .andExpect(jsonPath(CONDITIONS, 1).value(empty()))
                .andExpect(jsonPath(CONDITIONS, 2).value(hasItem("openaccess")));
    }

    @Test
    public void cmdiFileStaysTheSameFileWhenItsBundleChanges() throws Exception {
        WorkspaceItem witem = createSubmission();
        Bitstream cmdi = createFile(witem.getItem(), "a.cmdi", Constants.CONTENT_BUNDLE_NAME, "first");
        attachLicense(cmdi);
        patchAsSubmitter(witem, new AddOperation(FILES + "0/accessConditions/-", Map.of("name", "administrator")))
                .andExpect(status().isOk());

        patchAsAdmin(witem, new AddOperation(HAS_CMDI, List.of(Map.of("value", "true"))));
        assertSameFileInBundle(witem, cmdi, Constants.METADATA_BUNDLE_NAME);
        assertTrue(clarinLicenseResourceMappingService.findByBitstreamUUID(context, cmdi.getID()).isEmpty());

        patchAsAdmin(witem, new RemoveOperation(HAS_CMDI));
        assertSameFileInBundle(witem, cmdi, Constants.CONTENT_BUNDLE_NAME);
    }

    @Test
    public void cmdiFileRenamedToAnotherEndingReturnsToTheOtherFiles() throws Exception {
        WorkspaceItem witem = createSubmission("true");
        attachLicense(createFile(witem.getItem(), "data.zip", Constants.CONTENT_BUNDLE_NAME));
        Bitstream manifest = createFile(witem.getItem(), "mets.xml", Constants.METADATA_BUNDLE_NAME);
        Bitstream cmdi = createFile(witem.getItem(), "a.cmdi", Constants.METADATA_BUNDLE_NAME, "first");
        patchAsSubmitter(witem, new AddOperation(LAST_FILE + "/accessConditions/-", Map.of("name", "administrator")))
                .andExpect(status().isOk());

        patchAsSubmitter(witem, new AddOperation(LAST_FILE + "/metadata/dc.title", List.of(Map.of("value", "a.xml"))))
                .andExpect(status().isOk());

        assertBundle(cmdi, Constants.CONTENT_BUNDLE_NAME);
        assertBundle(manifest, Constants.METADATA_BUNDLE_NAME);
        assertEquals(1, clarinLicenseResourceMappingService.findByBitstreamUUID(context, cmdi.getID()).size());
        assertFiles(witem, "data.zip", "mets.xml", "a.xml");
        getSubmission(witem)
                .andExpect(jsonPath("$.sections.upload.files[2].uuid", is(cmdi.getID().toString())))
                .andExpect(jsonPath(DESCRIPTIONS, 2).value(contains("first")))
                .andExpect(jsonPath(CONDITIONS, 2).value(contains("administrator")));
        getClient(getAuthToken(admin.getEmail(), password))
                .perform(get("/api/submission/workspaceitems/" + witem.getID() + "/item"))
                .andExpect(jsonPath("$.metadata['local.files.count'][0].value", is("2")));
    }

    @Test
    public void supervisorRenamesACmdiFileToAnotherEnding() throws Exception {
        context.turnOffAuthorisationSystem();
        EPerson supervisor = EPersonBuilder.createEPerson(context).withEmail("supervisor@example.com")
                .withPassword(password).withCanLogin(true).build();
        Group supervisors = GroupBuilder.createGroup(context).withName("Supervisors").addMember(supervisor).build();
        context.restoreAuthSystemState();
        WorkspaceItem witem = createSubmission("true");
        createFile(witem.getItem(), "data.zip", Constants.CONTENT_BUNDLE_NAME);
        Bitstream cmdi = createFile(witem.getItem(), "a.cmdi", Constants.METADATA_BUNDLE_NAME);
        getClient(getAuthToken(admin.getEmail(), password)).perform(post("/api/core/supervisionorders")
                        .param("uuid", witem.getItem().getID().toString())
                        .param("group", supervisors.getID().toString())
                        .param("type", "EDITOR")
                        .contentType(contentType))
                .andExpect(status().isCreated());

        patchAs(getAuthToken(supervisor.getEmail(), password), witem,
                new ReplaceOperation(FILES + "1/metadata/dc.title/0", Map.of("value", "a.xml")))
                .andExpect(status().isOk());

        assertBundle(cmdi, Constants.CONTENT_BUNDLE_NAME);
        assertFiles(witem, "data.zip", "a.xml");
    }

    @Test
    public void otherFileOfTheMetadataBundleStaysThereWhenItIsRenamed() throws Exception {
        WorkspaceItem witem = createSubmission("true");
        Bitstream manifest = createFile(witem.getItem(), "mets.xml", Constants.METADATA_BUNDLE_NAME);

        patchAsSubmitter(witem, new ReplaceOperation(FILES + "0/metadata/dc.title/0", Map.of("value", "manifest.xml")))
                .andExpect(status().isOk());

        assertBundle(manifest, Constants.METADATA_BUNDLE_NAME);
    }

    @Test
    public void cmdiFileRenamedThereAndBackByAReviewerIsInTheMetadataBundle() throws Exception {
        ClaimedTask task = createTaskOfAReviewer();
        Item item = task.getWorkflowItem().getItem();
        context.turnOffAuthorisationSystem();
        itemService.addMetadata(context, item, "local", "hasCMDI", null, null, "true");
        itemService.update(context, item);
        context.restoreAuthSystemState();
        Bitstream cmdi = createFile(item, "a.cmdi", Constants.METADATA_BUNDLE_NAME);

        patchAsReviewer(task, new ReplaceOperation(FILES + "0/metadata/dc.title/0", Map.of("value", "a.xml")))
                .andExpect(status().isOk());
        assertBundle(cmdi, Constants.CONTENT_BUNDLE_NAME);

        patchAsReviewer(task, new ReplaceOperation(FILES + "0/metadata/dc.title/0", Map.of("value", "a.cmdi")))
                .andExpect(status().isOk());
        assertBundle(cmdi, Constants.METADATA_BUNDLE_NAME);
    }

    @Test
    public void reviewerRemovesAFileWithoutTheAgreementButCannotReadIt() throws Exception {
        ClaimedTask task = createTaskOfAReviewer();
        Item item = task.getWorkflowItem().getItem();
        Bitstream file = createFile(item, "data.zip", Constants.CONTENT_BUNDLE_NAME);
        attachLicense(file);

        getClient(getAuthToken(eperson.getEmail(), password))
                .perform(get("/api/core/bitstreams/" + file.getID() + "/content"))
                .andExpect(status().isForbidden());

        patchAsReviewer(task, new RemoveOperation(FILES + "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections.upload.files", hasSize(0)));
    }

    private ClaimedTask createTaskOfAReviewer() throws Exception {
        context.turnOffAuthorisationSystem();
        context.setCurrentUser(admin);
        ClaimedTask task = ClaimedTaskBuilder.createClaimedTask(context, collection, eperson)
                .withTitle("Reviewed item").withIssueDate("2017-10-17").build();
        task.setStepID("editstep");
        task.setActionID("editaction");
        context.restoreAuthSystemState();
        return task;
    }

    private ResultActions patchAsReviewer(ClaimedTask task, Operation operation) throws Exception {
        return getClient(getAuthToken(eperson.getEmail(), password))
                .perform(patch("/api/workflow/workflowitems/" + task.getWorkflowItem().getID())
                        .content(getPatchContent(List.of(operation)))
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON));
    }

    private WorkspaceItem createSubmission(String... hasCMDI) {
        context.turnOffAuthorisationSystem();
        context.setCurrentUser(eperson);
        WorkspaceItemBuilder builder = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
                .withTitle("Submission").withIssueDate("2017-10-17");
        for (String value : hasCMDI) {
            builder.withMetadata("local", "hasCMDI", null, value);
        }
        WorkspaceItem witem = builder.build();
        context.restoreAuthSystemState();
        return witem;
    }

    private WorkspaceItem createSubmissionWithTwoCmdiFiles() throws Exception {
        WorkspaceItem witem = createSubmission("true");
        createFile(witem.getItem(), "data.zip", Constants.CONTENT_BUNDLE_NAME, "first", "second");
        createFile(witem.getItem(), "a.cmdi", Constants.METADATA_BUNDLE_NAME, "first", "second");
        createFile(witem.getItem(), "b.cmdi", Constants.METADATA_BUNDLE_NAME, "first", "second");
        return witem;
    }

    private Bitstream createFile(Item item, String name, String bundle, String... descriptions) throws Exception {
        context.turnOffAuthorisationSystem();
        try (InputStream content = IOUtils.toInputStream(name, StandardCharsets.UTF_8)) {
            BitstreamBuilder builder = BitstreamBuilder.createBitstream(context, item, content, bundle).withName(name);
            for (String description : descriptions) {
                builder.withMetadata("dc", "description", null, null, description);
            }
            return builder.build();
        } finally {
            context.restoreAuthSystemState();
        }
    }

    private void attachLicense(Bitstream file) throws Exception {
        context.turnOffAuthorisationSystem();
        ClarinLicenseLabel label = ClarinLicenseLabelBuilder.createClarinLicenseLabel(context).build();
        label.setLabel("RES");
        label.setTitle("Restricted");
        clarinLicenseLabelService.update(context, label);
        ClarinLicense license = ClarinLicenseBuilder.createClarinLicense(context).build();
        license.setName("License with an agreement");
        license.setDefinition("http://example.com/license");
        license.setConfirmation(ASK_ALWAYS);
        license.setLicenseLabels(new HashSet<>(Set.of(label)));
        clarinLicenseService.update(context, license);
        clarinLicenseResourceMappingService.attachLicense(context, license, file);
        context.restoreAuthSystemState();
        context.commit();
    }

    private ResultActions patchAsSubmitter(WorkspaceItem witem, Operation operation) throws Exception {
        return patchAs(getAuthToken(eperson.getEmail(), password), witem, operation);
    }

    /**
     * The file is moved by the first change after the one that sets or removes local.hasCMDI.
     */
    private void patchAsAdmin(WorkspaceItem witem, Operation operation) throws Exception {
        String token = getAuthToken(admin.getEmail(), password);
        patchAs(token, witem, operation).andExpect(status().isOk());
        patchAs(token, witem, new ReplaceOperation("/sections/traditionalpageone/dc.title/0",
                Map.of("value", "New title"))).andExpect(status().isOk());
    }

    private ResultActions patchAs(String token, WorkspaceItem witem, Operation operation) throws Exception {
        return getClient(token).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(getPatchContent(List.of(operation)))
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON));
    }

    private ResultActions getSubmission(WorkspaceItem witem) throws Exception {
        return getClient(getAuthToken(eperson.getEmail(), password))
                .perform(get("/api/submission/workspaceitems/" + witem.getID())).andExpect(status().isOk());
    }

    private void assertFiles(WorkspaceItem witem, String... names) throws Exception {
        getSubmission(witem).andExpect(
                jsonPath("$.sections.upload.files[*].metadata['dc.title'][0].value", contains(names)));
    }

    private void assertDescriptionsOfTheLastFile(WorkspaceItem witem, String... descriptions) throws Exception {
        getSubmission(witem)
                .andExpect(jsonPath(DESCRIPTIONS, 0).value(contains("first", "second")))
                .andExpect(jsonPath(DESCRIPTIONS, 1).value(contains("first", "second")))
                .andExpect(jsonPath(DESCRIPTIONS, 2).value(contains(descriptions)));
    }

    private void assertBundle(Bitstream file, String bundle) throws Exception {
        getClient(getAuthToken(admin.getEmail(), password))
                .perform(get("/api/core/bitstreams/" + file.getID() + "/bundle"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name", is(bundle)));
    }

    private void assertSameFileInBundle(WorkspaceItem witem, Bitstream file, String bundle) throws Exception {
        assertBundle(file, bundle);
        getClient(getAuthToken(eperson.getEmail(), password))
                .perform(get("/api/core/bitstreams/" + file.getID() + "/content"))
                .andExpect(status().isOk());
        getSubmission(witem)
                .andExpect(jsonPath("$.sections.upload.files[*].uuid", contains(file.getID().toString())))
                .andExpect(jsonPath(DESCRIPTIONS, 0).value(contains("first")))
                .andExpect(jsonPath(CONDITIONS, 0).value(contains("administrator")));
    }
}
