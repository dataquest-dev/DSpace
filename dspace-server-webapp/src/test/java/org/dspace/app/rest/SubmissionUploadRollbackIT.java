/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.springframework.data.rest.webmvc.RestMediaTypes.TEXT_URI_LIST_VALUE;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.SequenceInputStream;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.dspace.app.rest.test.AbstractControllerIntegrationTest;
import org.dspace.builder.ClaimedTaskBuilder;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.WorkspaceItemBuilder;
import org.dspace.content.Bitstream;
import org.dspace.content.Collection;
import org.dspace.content.Item;
import org.dspace.content.WorkspaceItem;
import org.dspace.content.service.BitstreamService;
import org.dspace.content.service.InstallItemService;
import org.dspace.content.service.ItemService;
import org.dspace.content.service.WorkspaceItemService;
import org.dspace.core.Context;
import org.dspace.eperson.EPerson;
import org.dspace.services.ConfigurationService;
import org.dspace.xmlworkflow.storedcomponents.ClaimedTask;
import org.dspace.xmlworkflow.storedcomponents.service.XmlWorkflowItemService;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A file upload that fails, or that ends after its submission was deposited, must not change the item.
 */
public class SubmissionUploadRollbackIT extends AbstractControllerIntegrationTest {

    private static final String WORKSPACE_ITEMS = "/api/submission/workspaceitems/";
    private static final String WORKFLOW_ITEMS = "/api/workflow/workflowitems/";
    private static final byte[] CONTENT = {1};

    @Autowired
    private BitstreamService bitstreamService;
    @Autowired
    private ConfigurationService configurationService;
    @Autowired
    private InstallItemService installItemService;
    @Autowired
    private ItemService itemService;
    @Autowired
    private WorkspaceItemService workspaceItemService;
    @Autowired
    private XmlWorkflowItemService workflowItemService;

    private Collection collection;
    private Collection reviewedCollection;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        configurationService.setProperty("webui.submit.upload.required", false);

        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context).withName("Community").build();
        collection = CollectionBuilder.createCollection(context, parentCommunity).withName("Collection")
                .withSubmitterGroup(eperson).build();
        // Step 2 of the workflow lets the reviewer edit the submission
        reviewedCollection = CollectionBuilder.createCollection(context, parentCommunity).withName("Reviewed")
                .withSubmitterGroup(eperson).withWorkflowGroup(2, admin).build();
        context.restoreAuthSystemState();
    }

    @Test
    public void depositWhileTheFirstFileIsStored() throws Exception {
        WorkspaceItem submission = createSubmission(collection, false);
        Item item = submission.getItem();

        int uploadStatus = uploadWhile(eperson, WORKSPACE_ITEMS + submission.getID(), () -> deposit(submission));

        assertArchivedWithFiles(item);
        assertEquals("status of the upload", 404, uploadStatus);
    }

    @Test
    public void depositWhileTheSecondFileIsStored() throws Exception {
        WorkspaceItem submission = createSubmission(collection, true);
        Item item = submission.getItem();

        int uploadStatus = uploadWhile(eperson, WORKSPACE_ITEMS + submission.getID(), () -> deposit(submission));

        assertArchivedWithFiles(item, "first.txt");
        assertEquals("status of the upload", 404, uploadStatus);
    }

    /** The administrator may add files to an archived item, so nothing stops this upload before its end. */
    @Test
    public void depositWhileTheFileOfAnAdministratorIsStored() throws Exception {
        WorkspaceItem submission = createSubmission(collection, true);
        Item item = submission.getItem();

        int uploadStatus = uploadWhile(admin, WORKSPACE_ITEMS + submission.getID(), () -> deposit(submission));

        assertArchivedWithFiles(item, "first.txt");
        assertEquals("status of the upload", 404, uploadStatus);
    }

    /** The upload ends when the deposit has changed the item, but has not committed it yet. */
    @Test
    public void uploadEndsBeforeTheCommitOfTheDeposit() throws Exception {
        WorkspaceItem submission = createSubmission(collection, true);
        Item item = submission.getItem();
        CountDownLatch changed = new CountDownLatch(1);

        int uploadStatus = uploadWhile(admin, WORKSPACE_ITEMS + submission.getID(), () -> {
            CompletableFuture.runAsync(() -> depositWithSlowCommit(submission.getID(), changed));
            await(changed);
        });

        assertArchivedWithFiles(item, "first.txt");
        assertEquals("status of the upload", 404, uploadStatus);
    }

    @Test
    public void depositToWorkflowWhileAFileIsStored() throws Exception {
        WorkspaceItem submission = createSubmission(reviewedCollection, false);
        Item item = submission.getItem();

        int uploadStatus = uploadWhile(eperson, WORKSPACE_ITEMS + submission.getID(), () -> deposit(submission));

        assertPlace(item, false, false, true);
        assertFiles(item);
        assertEquals("status of the upload", 404, uploadStatus);
    }

    @Test
    public void approvalWhileTheFileOfTheReviewerIsStored() throws Exception {
        ClaimedTask task = createClaimedTask();
        Item item = task.getWorkflowItem().getItem();
        MockMvc reviewer = getClient(getAuthToken(admin.getEmail(), password));

        int uploadStatus = uploadWhile(admin, WORKFLOW_ITEMS + task.getWorkflowItem().getID(), () ->
            reviewer.perform(post("/api/workflow/claimedtasks/" + task.getID())
                            .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("submit_approve", "true"))
                    .andExpect(status().isNoContent()));

        assertArchivedWithFiles(item);
        assertEquals("status of the upload", 404, uploadStatus);
    }

    @Test
    public void failedUploadToWorkspaceItemStoresNothing() throws Exception {
        WorkspaceItem submission = createSubmission(collection, true);

        assertFailedUploadStoresNothing(eperson, WORKSPACE_ITEMS + submission.getID(), submission.getItem(),
                "first.txt");
        assertPlace(submission.getItem(), false, true, false);
    }

    @Test
    public void failedUploadToWorkflowItemStoresNothing() throws Exception {
        ClaimedTask task = createClaimedTask();
        Item item = task.getWorkflowItem().getItem();

        assertFailedUploadStoresNothing(admin, WORKFLOW_ITEMS + task.getWorkflowItem().getID(), item);
        assertPlace(item, false, false, true);
    }

    @Test
    public void uploadToDepositedSubmissionIsNotFound() throws Exception {
        WorkspaceItem submission = createSubmission(collection, false);
        Item item = submission.getItem();
        String path = WORKSPACE_ITEMS + submission.getID();
        deposit(submission);

        getClient(getAuthToken(eperson.getEmail(), password))
                .perform(multipart(path).file(new MockMultipartFile("file", "late.txt", "text/plain", CONTENT)))
                .andExpect(status().isNotFound());

        assertArchivedWithFiles(item);
    }

    private WorkspaceItem createSubmission(Collection target, boolean withFile) throws Exception {
        context.turnOffAuthorisationSystem();
        context.setCurrentUser(eperson);
        WorkspaceItemBuilder builder = WorkspaceItemBuilder.createWorkspaceItem(context, target)
                .withTitle("Submission").withIssueDate("2026-12-28").grantLicense();
        if (withFile) {
            builder.withFulltext("first.txt", "first.txt", new ByteArrayInputStream(CONTENT));
        }
        WorkspaceItem submission = builder.build();
        context.restoreAuthSystemState();
        return submission;
    }

    private ClaimedTask createClaimedTask() throws Exception {
        context.turnOffAuthorisationSystem();
        context.setCurrentUser(eperson);
        ClaimedTask task = ClaimedTaskBuilder.createClaimedTask(context, reviewedCollection, admin)
                .withTitle("Submission").withIssueDate("2026-12-28").grantLicense().build();
        context.restoreAuthSystemState();
        return task;
    }

    private void deposit(WorkspaceItem submission) throws Exception {
        getClient(getAuthToken(eperson.getEmail(), password))
                .perform(post("/api/workflow/workflowitems").contentType(TEXT_URI_LIST_VALUE)
                        .content(WORKSPACE_ITEMS + submission.getID()))
                .andExpect(status().is2xxSuccessful());
    }

    private void depositWithSlowCommit(int id, CountDownLatch changed) {
        try (Context slowContext = new Context()) {
            slowContext.turnOffAuthorisationSystem();
            installItemService.installItem(slowContext, workspaceItemService.find(slowContext, id));
            // A query of items sends the changed item to the database
            itemService.countTotal(slowContext);
            changed.countDown();
            Thread.sleep(3000);
            slowContext.complete();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Uploads a file and runs the action while the server is storing it.
     *
     * @return the HTTP status of the upload
     */
    private int uploadWhile(EPerson user, String path, Action action) throws Exception {
        CountDownLatch storing = new CountDownLatch(1);
        CountDownLatch actionDone = new CountDownLatch(1);
        MockMultipartFile file = new MockMultipartFile("file", "second.txt", "text/plain", CONTENT) {
            @Override
            public InputStream getInputStream() {
                return new ByteArrayInputStream(CONTENT) {
                    @Override
                    public synchronized int read(byte[] buffer, int offset, int length) {
                        storing.countDown();
                        await(actionDone);
                        return super.read(buffer, offset, length);
                    }
                };
            }
        };
        MockMvc client = getClient(getAuthToken(user.getEmail(), password));
        CompletableFuture<Integer> upload = CompletableFuture.supplyAsync(() -> {
            try {
                return client.perform(multipart(path).file(file)).andReturn().getResponse().getStatus();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        try {
            assertTrue("the upload has started", storing.await(1, TimeUnit.MINUTES));
            action.run();
        } finally {
            actionDone.countDown();
        }
        return upload.get(1, TimeUnit.MINUTES);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(1, TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void assertFailedUploadStoresNothing(EPerson user, String path, Item item, String... files)
            throws Exception {
        int bitstreams = bitstreamService.countTotal(context);
        MockMultipartFile brokenFile = new MockMultipartFile("file", "broken.txt", "text/plain", CONTENT) {
            @Override
            public InputStream getInputStream() {
                // It breaks after the first byte, when the server already has a record of the file
                return new SequenceInputStream(new ByteArrayInputStream(CONTENT), new InputStream() {
                    @Override
                    public int read() throws IOException {
                        throw new InterruptedIOException("The connection was lost");
                    }
                });
            }
        };

        int uploadStatus = getClient(getAuthToken(user.getEmail(), password))
                .perform(multipart(path).file(brokenFile)).andReturn().getResponse().getStatus();

        assertEquals("bitstreams in the database", bitstreams, bitstreamService.countTotal(context));
        assertEquals("status of the upload", 422, uploadStatus);
        assertFiles(item, files);
    }

    private void assertArchivedWithFiles(Item item, String... files) throws Exception {
        assertPlace(item, true, false, false);
        getClient(getAuthToken(admin.getEmail(), password))
                .perform(get("/api/core/items/" + item.getID() + "/owningCollection"))
                .andExpect(status().isOk());
        assertFiles(item, files);
    }

    private void assertPlace(Item item, boolean archived, boolean workspace, boolean workflow) throws Exception {
        Item stored = reload(item.getID());
        assertEquals("archived, workspace, workflow", List.of(archived, workspace, workflow),
                List.of(stored.isArchived(), workspaceItemService.findByItem(context, stored) != null,
                        workflowItemService.findByItem(context, stored) != null));
    }

    private void assertFiles(Item item, String... files) throws Exception {
        assertEquals("files of the item", List.of(files), itemService.getBundles(reload(item.getID()), "ORIGINAL")
                .stream().flatMap(bundle -> bundle.getBitstreams().stream()).map(Bitstream::getName)
                .collect(Collectors.toList()));
    }

    /** The other request has its own session, so read the item from the database again. */
    private Item reload(UUID id) throws Exception {
        context.commit();
        context.uncacheEntities();
        return itemService.find(context, id);
    }

    private interface Action {
        void run() throws Exception;
    }
}
